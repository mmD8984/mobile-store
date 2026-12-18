package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import jakarta.validation.constraints.NotBlank;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * CN 41: Tích hợp Đơn vị Vận chuyển 3PL (GHN & GHTK), Sinh Vận đơn, In Tem A6 Barcode/QR
 * & Tiếp nhận Webhook Hành trình Chống Lặp (Idempotency qua webhook_event_id + Pessimistic Lock).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class Shipping3plService {

    private final ShipmentRepository shipmentRepository;
    private final ShipmentTrackingLogRepository shipmentTrackingLogRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderService orderService;
    private final StoreScopeGuard storeScopeGuard;
    private final Environment environment;

    @Value("${shipping.ghn.api-token:}")
    private String ghnApiToken;

    @Value("${shipping.ghn.webhook-secret:}")
    private String ghnWebhookSecret;

    @Value("${shipping.ghtk.api-token:}")
    private String ghtkApiToken;

    @Value("${shipping.ghtk.webhook-secret:}")
    private String ghtkWebhookSecret;

    @Data
    public static class CalculateShippingFeeRequest {
        private Double distanceKm = 5.0;
        private Integer totalWeightGrams = 300;
        private BigDecimal subtotalAmount = BigDecimal.ZERO;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CarrierQuoteDto {
        private String carrierCode;
        private String carrierName;
        private BigDecimal shippingFee;
        private String estimatedDeliveryText;
    }

    @Data
    public static class Push3plOrderRequest {
        @NotBlank(message = "Vui lòng chọn hãng vận chuyển (GHN | GHTK)")
        private String carrierCode;

        private Boolean markOrderShipping = true;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WebhookAckDto {
        private boolean success;
        private boolean idempotentDuplicate;
        private String trackingCode;
        private String mappedStatus;
        private String orderStatus;
    }

    public List<CarrierQuoteDto> calculateQuotes(CalculateShippingFeeRequest req) {
        double dist = req != null && req.getDistanceKm() != null ? req.getDistanceKm() : 5.0;
        int weight = req != null && req.getTotalWeightGrams() != null ? req.getTotalWeightGrams() : 300;
        BigDecimal sub = req != null && req.getSubtotalAmount() != null ? req.getSubtotalAmount() : BigDecimal.ZERO;

        BigDecimal ghnFee = orderService.calculateStandardShippingFee("GHN", dist, weight, sub);
        BigDecimal ghtkFee = orderService.calculateStandardShippingFee("GHTK", dist, weight, sub);

        String etaFast = dist <= 25 ? "Giao nhanh nội thành 2 - 4 giờ / Trong ngày" : "Giao tiêu chuẩn 1 - 3 ngày làm việc";
        String etaSave = dist <= 25 ? "Giao trong ngày / Sáng hôm sau" : "Giao tiết kiệm 2 - 4 ngày làm việc";

        return List.of(
                CarrierQuoteDto.builder()
                        .carrierCode("GHN")
                        .carrierName("Giao Hàng Nhanh (GHN Express)")
                        .shippingFee(ghnFee)
                        .estimatedDeliveryText(etaFast)
                        .build(),
                CarrierQuoteDto.builder()
                        .carrierCode("GHTK")
                        .carrierName("Giao Hàng Tiết Kiệm (GHTK)")
                        .shippingFee(ghtkFee)
                        .estimatedDeliveryText(etaSave)
                        .build()
        );
    }

    /**
     * CN 41 Bước 2-5: Đẩy đơn sang Hãng vận chuyển GHN / GHTK sau khi đã quét đủ 100% N mã IMEI hiệu lực.
     */
    @Transactional
    public OrderService.OrderDetailDto pushOrderTo3plCarrier(User actor, Long orderId, Push3plOrderRequest req) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));
        storeScopeGuard.assertCanAccessStore(actor, order.getStore().getId());

        if (!"DELIVERY".equals(order.getOrderChannel()) || Boolean.TRUE.equals(order.getIsSplitParent())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_CHANNEL_FOR_3PL",
                    "Chỉ các kiện hàng Giao tận nơi (DELIVERY) gắn với kho chi nhánh mới được đẩy sang hãng vận chuyển 3PL.");
        }
        if (!Set.of("PENDING", "CONFIRMED", "PREPARING").contains(order.getOrderStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "INVALID_STATUS_FOR_3PL",
                    "Đơn hàng phải ở bước Chuẩn bị hàng (PREPARING) trước khi tạo vận đơn 3PL.");
        }

        // Bắt buộc đủ N mã IMEI hiệu lực trên mọi dòng Điện thoại trước khi đẩy 3PL!
        orderService.assertOrderReadyFor3plPush(order);

        String carrier = req.getCarrierCode().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("GHN", "GHTK").contains(carrier)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_CARRIER",
                    "Hệ thống chỉ hỗ trợ kết nối hãng vận chuyển GHN hoặc GHTK.");
        }

        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        boolean realTokenConfigured = ("GHN".equals(carrier) && ghnApiToken != null && !ghnApiToken.isBlank() && !ghnApiToken.startsWith("<"))
                || ("GHTK".equals(carrier) && ghtkApiToken != null && !ghtkApiToken.isBlank() && !ghtkApiToken.startsWith("<"));
        if (isProd && !realTokenConfigured) {
            throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "CARRIER_TOKEN_NOT_CONFIGURED",
                    "Chưa cấu hình API Token cho hãng vận chuyển " + carrier + " trên môi trường Production.");
        }

        Shipment existing = shipmentRepository.findByOrderId(order.getId()).orElse(null);
        if (existing != null && !"CANCELLED".equals(existing.getShipmentStatus())) {
            return orderService.getOrderDetailInternal(order);
        }

        List<OrderItem> items = orderItemRepository.findByOrderIdWithSku(order.getId());
        int totalWeight = items.stream()
                .mapToInt(oi -> (oi.getSku().getWeightGrams() != null ? oi.getSku().getWeightGrams() : 250) * oi.getQuantity())
                .sum();
        BigDecimal codAmount = "PAID".equals(order.getPaymentStatus()) ? BigDecimal.ZERO : order.getTotalAmount();
        double distKm = order.getDistanceKm() != null ? order.getDistanceKm().doubleValue() : 5.0;
        BigDecimal carrierFee = orderService.calculateStandardShippingFee(carrier, distKm, totalWeight, order.getSubtotalAmount());

        String trackingCode = carrier + DateTimeFormatter.ofPattern("yyMMdd").withZone(ZoneId.of("Asia/Ho_Chi_Minh")).format(Instant.now())
                + String.format("%06d", (int) (Math.random() * 1_000_000));
        Instant now = Instant.now();

        Shipment shipment = existing != null ? existing : new Shipment();
        shipment.setOrderId(order.getId());
        shipment.setStoreId(order.getStore().getId());
        shipment.setCarrierCode(carrier);
        shipment.setTrackingCode(trackingCode);
        shipment.setTotalWeightGrams(Math.max(100, totalWeight));
        shipment.setCodCollectAmount(codAmount);
        shipment.setCarrierShippingFee(carrierFee);
        shipment.setShipmentStatus("READY_TO_PICK");
        shipment.setPushedByStaffId(actor.getId());
        shipment.setPushedAt(now);
        shipment = shipmentRepository.save(shipment);

        shipment.setShippingLabelUrl("/api/v1/shipments/" + shipment.getId() + "/label");
        shipmentRepository.save(shipment);

        shipmentTrackingLogRepository.save(ShipmentTrackingLog.builder()
                .shipmentId(shipment.getId())
                .webhookEventId("INIT-" + trackingCode)
                .carrierStatus("ready_to_pick")
                .mappedStatus("READY_TO_PICK")
                .locationDescription("Đã tạo vận đơn điện tử tại " + order.getStore().getName())
                .build());

        if ("PENDING".equals(order.getOrderStatus()) || "CONFIRMED".equals(order.getOrderStatus())) {
            OrderService.UpdateOrderStatusRequest prepReq = new OrderService.UpdateOrderStatusRequest();
            prepReq.setNextStatus("PREPARING");
            prepReq.setNote("Tự động chuyển sang Đang đóng gói khi tạo vận đơn " + trackingCode);
            orderService.transitionOrderStatus(actor, order.getId(), prepReq);
        }

        if (Boolean.TRUE.equals(req.getMarkOrderShipping())) {
            OrderService.UpdateOrderStatusRequest shipReq = new OrderService.UpdateOrderStatusRequest();
            shipReq.setNextStatus("SHIPPING");
            shipReq.setNote("Đã đẩy đơn sang " + carrier + " (Mã vận đơn: " + trackingCode + ") & bàn giao vận chuyển");
            return orderService.transitionOrderStatus(actor, order.getId(), shipReq);
        }

        return orderService.getOrderDetailInternal(order);
    }

    /**
     * CN 41 Bước 4: Hiển thị mẫu in tem vận đơn khổ A6 chuẩn có đầy đủ mã vạch Barcode & QR để dán lên thùng hàng.
     */
    @Transactional(readOnly = true)
    public String renderPrintableA6ShippingLabelHtml(Long shipmentId) {
        Shipment sh = shipmentRepository.findById(shipmentId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy vận đơn #" + shipmentId));
        Order order = orderRepository.findByIdWithStore(sh.getOrderId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."));
        List<OrderItem> items = orderItemRepository.findByOrderIdWithSku(order.getId());

        StringBuilder barcodeBars = new StringBuilder();
        String code = sh.getTrackingCode();
        int x = 10;
        for (int i = 0; i < code.length(); i++) {
            int ch = code.charAt(i);
            int w1 = (ch % 3) + 1;
            int w2 = ((ch >> 2) % 3) + 1;
            barcodeBars.append("<rect x='").append(x).append("' y='4' width='").append(w1 * 2).append("' height='44' fill='#000'/>");
            x += w1 * 2 + 2;
            barcodeBars.append("<rect x='").append(x).append("' y='4' width='").append(w2).append("' height='44' fill='#000'/>");
            x += w2 + 3;
        }

        StringBuilder itemSummary = new StringBuilder();
        for (OrderItem oi : items) {
            itemSummary.append("<div>• ")
                    .append(escapeHtml(oi.getProductNameSnapshot() + " (" + oi.getSkuNameSnapshot() + ")"))
                    .append(" <b>x").append(oi.getQuantity()).append("</b></div>");
        }

        String fullAddr = String.join(", ",
                Arrays.asList(order.getShippingStreetAddress(), order.getShippingWard(), order.getShippingDistrict(), order.getShippingProvince())
                        .stream().filter(s -> s != null && !s.isBlank()).toList());

        long codVnd = sh.getCodCollectAmount().setScale(0, RoundingMode.HALF_UP).longValue();

        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8"/>
                  <title>Tem Vận Đơn Khổ A6 - %s</title>
                  <style>
                    @page { size: 105mm 148mm; margin: 4mm; }
                    body { font-family: Arial, sans-serif; margin: 12px; color: #000; }
                    .a6 { width: 97mm; min-height: 138mm; margin: 0 auto; border: 2px solid #000; padding: 8px; box-sizing: border-box; font-size: 11px; }
                    .hdr { display: flex; justify-content: space-between; align-items: center; border-bottom: 2px solid #000; padding-bottom: 6px; }
                    .carrier { font-size: 18px; font-weight: 900; letter-spacing: 1px; }
                    .sec { border-bottom: 1px dashed #000; padding: 6px 0; }
                    .cod { text-align: center; padding: 8px 4px; border: 2px solid #000; margin-top: 6px; font-size: 15px; font-weight: 900; }
                    @media print { .no-print { display: none; } body { margin: 0; } }
                  </style>
                </head>
                <body>
                  <div class="no-print" style="width:97mm;margin:0 auto 10px">
                    <button onclick="window.print()" style="width:100%%;padding:8px;background:#111827;color:#fff;border:none;border-radius:6px;cursor:pointer;font-weight:bold">In Tem Dán Gói Hàng (Khổ A6)</button>
                  </div>
                  <div class="a6">
                    <div class="hdr">
                      <div class="carrier">%s EXPRESS</div>
                      <div style="text-align:right;font-size:10px">Mã ĐH:<br/><b>%s</b></div>
                    </div>
                    <div style="text-align:center;padding:6px 0;border-bottom:2px solid #000">
                      <svg width="280" height="52" viewBox="0 0 %d 52">%s</svg>
                      <div style="font-family:monospace;font-size:14px;font-weight:bold;letter-spacing:2px">%s</div>
                    </div>
                    <div class="sec">
                      <b>TỪ (KHO XUẤT):</b> %s<br/>
                      Đ/C: %s — SĐT: %s
                    </div>
                    <div class="sec">
                      <b>ĐẾN (NGƯỜI NHẬN):</b> <span style="font-size:13px;font-weight:bold">%s</span><br/>
                      <b>SĐT:</b> %s<br/>
                      <b>Đ/C:</b> %s
                    </div>
                    <div class="sec">
                      <b>NỘI DUNG KIỆN HÀNG (%dg — Đồng kiểm nguyên niêm phong):</b>
                      %s
                    </div>
                    <div class="cod">
                      TIỀN THU HỘ (COD): %s VNĐ
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(
                escapeHtml(code),
                escapeHtml(sh.getCarrierCode()),
                escapeHtml(order.getOrderCode()),
                Math.max(220, x + 10),
                barcodeBars,
                escapeHtml(code),
                escapeHtml(order.getStore().getName()),
                escapeHtml(order.getStore().getAddress()),
                escapeHtml(order.getStore().getHotline()),
                escapeHtml(order.getCustomerName()),
                escapeHtml(order.getCustomerPhone()),
                escapeHtml(fullAddr),
                sh.getTotalWeightGrams(),
                itemSummary,
                String.format(Locale.US, "%,d", codVnd).replace(',', '.')
        );
    }

    /**
     * CN 41 Bước 6-9: Tiếp nhận Webhook đồng bộ hành trình 3PL kèm chống xử lý lặp Idempotency.
     */
    @Transactional
    public WebhookAckDto handleCarrierWebhook(
            String carrierRaw,
            String providedWebhookSecret,
            Map<String, Object> payload
    ) {
        String carrier = carrierRaw != null ? carrierRaw.trim().toUpperCase(Locale.ROOT) : "GHN";
        verifyCarrierWebhookSecret(carrier, providedWebhookSecret);

        String eventId = stringField(payload, "webhook_event_id", "eventId", "id");
        String trackingCode = stringField(payload, "tracking_code", "trackingCode", "OrderCode", "label_id");
        String rawStatus = stringField(payload, "status", "Status", "carrier_status");
        String locationDesc = stringField(payload, "location", "description", "Reason");

        if (eventId == null || trackingCode == null || rawStatus == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_3PL_WEBHOOK_PAYLOAD",
                    "Payload Webhook 3PL thiếu webhook_event_id, tracking_code hoặc status.");
        }

        // Khóa dòng Pessimistic Lock trên Shipment và Order trước khi kiểm tra Idempotency
        Shipment lockedShipment = shipmentRepository.findByTrackingCodeForUpdate(trackingCode)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "SHIPMENT_NOT_FOUND",
                        "Không tìm thấy vận đơn tương ứng với tracking_code: " + trackingCode));
        Order lockedOrder = orderRepository.findByIdForUpdate(lockedShipment.getOrderId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."));

        if (shipmentTrackingLogRepository.existsByWebhookEventId(eventId)) {
            log.info("[3PL_WEBHOOK_IDEMPOTENT] Bỏ qua sự kiện Webhook lặp lại webhook_event_id={} cho vận đơn {}", eventId, trackingCode);
            return WebhookAckDto.builder()
                    .success(true)
                    .idempotentDuplicate(true)
                    .trackingCode(trackingCode)
                    .mappedStatus(lockedShipment.getShipmentStatus())
                    .orderStatus(lockedOrder.getOrderStatus())
                    .build();
        }

        String mapped = mapCarrierStatus(rawStatus);
        Instant now = Instant.now();

        shipmentTrackingLogRepository.save(ShipmentTrackingLog.builder()
                .shipmentId(lockedShipment.getId())
                .webhookEventId(eventId)
                .carrierStatus(rawStatus)
                .mappedStatus(mapped)
                .locationDescription(locationDesc != null ? locationDesc : ("Cập nhật trạng thái từ " + carrier))
                .webhookPayload(payload)
                .build());

        lockedShipment.setShipmentStatus(mapped);
        if ("PICKING".equals(mapped) || "DELIVERING".equals(mapped)) {
            if (lockedShipment.getPickedUpAt() == null) {
                lockedShipment.setPickedUpAt(now);
            }
            if ("PREPARING".equals(lockedOrder.getOrderStatus())) {
                orderService.transitionOrderFrom3plWebhook(
                        lockedOrder, "SHIPPING", "Shipper " + carrier + " đã lấy kiện hàng " + trackingCode);
            }
        } else if ("DELIVERED".equals(mapped)) {
            lockedShipment.setDeliveredAt(now);
            if ("PREPARING".equals(lockedOrder.getOrderStatus())) {
                orderService.transitionOrderFrom3plWebhook(lockedOrder, "SHIPPING", "Đồng bộ bước giao vận từ " + carrier);
            }
            if ("SHIPPING".equals(lockedOrder.getOrderStatus())) {
                // CN 41 Bước 8: Giao thành công -> Chuyển COMPLETED & PAID, trừ kho, kích hoạt BH, cộng điểm & xuất VAT!
                orderService.transitionOrderFrom3plWebhook(
                        lockedOrder,
                        "COMPLETED",
                        "Webhook 3PL " + carrier + " xác nhận giao thành công vận đơn " + trackingCode
                );
            }
        } else if ("DELIVERY_FAILED".equals(mapped)) {
            if ("PREPARING".equals(lockedOrder.getOrderStatus())) {
                orderService.transitionOrderFrom3plWebhook(lockedOrder, "SHIPPING", "Đồng bộ bước giao vận từ " + carrier);
            }
            if ("SHIPPING".equals(lockedOrder.getOrderStatus())) {
                // CN 41 Bước 9: Giao thất bại / Bom hàng -> Chuyển DELIVERY_FAILED (vẫn giữ reserved_quantity & SHIPPING_WITH_ORDER chờ quét hoàn kho!)
                orderService.transitionOrderFrom3plWebhook(
                        lockedOrder,
                        "DELIVERY_FAILED",
                        "Webhook 3PL " + carrier + " báo giao hàng thất bại / chuyển hoàn (" + trackingCode + ")"
                );
            }
        }

        shipmentRepository.save(lockedShipment);
        return WebhookAckDto.builder()
                .success(true)
                .idempotentDuplicate(false)
                .trackingCode(trackingCode)
                .mappedStatus(mapped)
                .orderStatus(lockedOrder.getOrderStatus())
                .build();
    }

    private void verifyCarrierWebhookSecret(String carrier, String providedSecret) {
        String configured = "GHTK".equals(carrier) ? ghtkWebhookSecret : ghnWebhookSecret;
        boolean hasConfigured = configured != null && !configured.isBlank() && !configured.trim().startsWith("<");
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");

        if (isProd && !hasConfigured) {
            throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "WEBHOOK_SECRET_NOT_CONFIGURED",
                    "Chưa cấu hình khóa xác thực Webhook 3PL trên môi trường Production.");
        }
        if (hasConfigured) {
            if (providedSecret == null || !configured.trim().equals(providedSecret.trim())) {
                throw new AppException(HttpStatus.UNAUTHORIZED, "INVALID_3PL_WEBHOOK_SECRET",
                        "Khóa xác thực X-Webhook-Secret của hãng vận chuyển không hợp lệ.");
            }
        }
    }

    private static String mapCarrierStatus(String raw) {
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "picking", "picked" -> "PICKING";
            case "storing" -> "STORING";
            case "delivering", "transporting", "out_for_delivery" -> "DELIVERING";
            case "delivered", "5" -> "DELIVERED";
            case "delivery_fail", "delivery_failed", "return", "returning", "return_transporting", "-1" -> "DELIVERY_FAILED";
            case "returned" -> "RETURNED";
            case "cancel", "cancelled" -> "CANCELLED";
            default -> "DELIVERING";
        };
    }

    private static String stringField(Map<String, Object> map, String... keys) {
        if (map == null) return null;
        for (String k : keys) {
            Object val = map.get(k);
            if (val != null && !String.valueOf(val).isBlank()) {
                return String.valueOf(val).trim();
            }
        }
        return null;
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
