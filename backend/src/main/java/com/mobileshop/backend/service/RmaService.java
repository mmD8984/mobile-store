package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import com.mobileshop.backend.util.ImeiValidator;
import com.mobileshop.backend.util.TextFormatUtils;
import jakarta.validation.constraints.NotBlank;
import lombok.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * CN 39: Quy trình Đổi/Trả Hàng & Thu hồi IMEI RMA 1-đổi-1 trong 30 ngày:
 * - Giữ nguyên lịch sử IMEI lỗi trong order_item_serials ở trạng thái RETURNED_DEFECTIVE (tuyệt đối không xóa).
 * - Khi đổi máy mới (EXCHANGE_SAME_SKU / EXCHANGE_OTHER_SKU): Quét IMEI mới (SOLD, kế thừa hạn bảo hành còn lại),
 *   liên kết replaced_by_serial_id từ IMEI cũ sang IMEI mới, trừ trực tiếp quantity (-1).
 * - Khi trả hàng hoàn tiền 1 máy trong lô N máy (RETURN_REFUND): Tính tiền hoàn riêng chiếc máy lỗi,
 *   chuyển đơn sang REFUND_PENDING để Kế toán hoàn tiền một phần (PARTIALLY_REFUNDED) hoặc toàn phần (REFUNDED).
 */
@Service
@RequiredArgsConstructor
public class RmaService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final RmaRequestRepository rmaRequestRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderItemSerialRepository orderItemSerialRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final ProductSerialRepository productSerialRepository;
    private final ProductSkuRepository productSkuRepository;
    private final StoreRepository storeRepository;
    private final StoreInventoryRepository storeInventoryRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final SystemConfigService systemConfigService;
    private final NotificationService notificationService;
    private final StoreScopeGuard storeScopeGuard;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ImeiRmaLookupDto {
        private Boolean eligible;
        private String ineligibilityReason;
        private Long daysSinceSold;
        private Integer maxWindowDays;
        private Long orderId;
        private String orderCode;
        private String orderChannel;
        private Long orderItemId;
        private Integer orderItemQuantity;
        private Long activeSoldSerialCount;
        private BigDecimal estimatedSingleUnitRefundAmount;
        private Long serialId;
        private String serialNumber;
        private String serialStatus;
        private Long skuId;
        private String skuCode;
        private String productName;
        private String skuName;
        private BigDecimal unitPrice;
        private String customerName;
        private String customerPhone;
        private Instant soldAt;
        private Instant warrantyExpiresAt;
        private List<String> availableReplacementImeisAtStore;
    }

    @Data
    public static class CreateRmaRequestInput {
        private Long storeId;

        @NotBlank(message = "Mã IMEI chiếc máy lỗi không được để trống")
        private String defectiveImei;

        // EXCHANGE_SAME_SKU | EXCHANGE_OTHER_SKU | RETURN_REFUND
        @NotBlank(message = "Phương án xử lý RMA là bắt buộc")
        private String rmaType;

        @NotBlank(message = "Nguyên nhân lỗi phần cứng không được để trống")
        private String defectReason;

        private String technicalAssessment;

        // Bắt buộc khi rmaType là EXCHANGE_SAME_SKU hoặc EXCHANGE_OTHER_SKU
        private String replacementImei;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RmaDto {
        private Long id;
        private String rmaCode;
        private Long orderId;
        private String orderCode;
        private String orderPaymentStatus;
        private Long orderItemId;
        private Long storeId;
        private String storeName;
        private String rmaType;
        private String returnedProductName;
        private String returnedSkuCode;
        private String returnedSkuName;
        private String returnedImei;
        private String replacementProductName;
        private String replacementSkuCode;
        private String replacementSkuName;
        private String replacementImei;
        private String defectReason;
        private String technicalAssessment;
        private BigDecimal priceDifferenceAmount;
        private BigDecimal refundAmount;
        private String status;
        private Instant completedAt;
        private Instant createdAt;
    }

    @Transactional(readOnly = true)
    public ImeiRmaLookupDto lookupSoldImeiForRma(User actor, String rawImei, Long requestedStoreId) {
        storeScopeGuard.requireStaffOrAdmin(actor);
        Long targetStoreId = actor.getRole() == Role.STAFF
                ? storeScopeGuard.requireTargetStoreId(actor, null)
                : requestedStoreId;

        String imei = rawImei != null ? rawImei.trim() : "";
        if (!ImeiValidator.is15Digits(imei)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_FORMAT",
                    "Mã IMEI tra cứu phải gồm đúng 15 chữ số.");
        }

        ProductSerial ps = productSerialRepository.findBySerialNumberWithSkuAndProduct(imei)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "SERIAL_NOT_FOUND",
                        "Không tìm thấy mã IMEI '" + imei + "' trong hệ thống."));

        List<OrderItemSerial> historyRows = orderItemSerialRepository.findBySerialNumberOrderByScannedAtDesc(imei);
        OrderItemSerial activeSoldRow = historyRows.stream()
                .filter(r -> "SOLD".equals(r.getSerialStatus()))
                .findFirst()
                .orElse(null);

        int windowDays = systemConfigService.getInt("RMA_EXCHANGE_WINDOW_DAYS", 30);

        if (!"SOLD".equals(ps.getStatus()) || activeSoldRow == null) {
            return ImeiRmaLookupDto.builder()
                    .eligible(false)
                    .ineligibilityReason("Mã IMEI này hiện ở trạng thái '" + ps.getStatus() + "', không phải máy đang lưu hành hợp lệ để đổi trả.")
                    .maxWindowDays(windowDays)
                    .serialId(ps.getId())
                    .serialNumber(ps.getSerialNumber())
                    .serialStatus(ps.getStatus())
                    .skuId(ps.getSku().getId())
                    .skuCode(ps.getSku().getSkuCode())
                    .productName(ps.getSku().getProduct().getName())
                    .skuName(ps.getSku().getName())
                    .build();
        }

        Order order = orderRepository.findByIdWithStore(activeSoldRow.getOrderId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng gốc của mã IMEI."));
        OrderItem orderItem = orderItemRepository.findById(activeSoldRow.getOrderItemId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy dòng sản phẩm gốc."));

        Instant baseTime = order.getCompletedAt() != null
                ? order.getCompletedAt()
                : (ps.getSoldAt() != null ? ps.getSoldAt() : order.getCreatedAt());
        long daysElapsed = Math.max(0, Duration.between(baseTime, Instant.now()).toDays());

        boolean withinWindow = daysElapsed <= windowDays;
        boolean orderCompleted = "COMPLETED".equals(order.getOrderStatus()) || "RETURNED_RMA".equals(order.getOrderStatus());
        boolean eligible = withinWindow && orderCompleted;
        String reason = null;
        if (!orderCompleted) {
            reason = "Đơn hàng gốc chưa ở trạng thái Hoàn tất (COMPLETED).";
        } else if (!withinWindow) {
            reason = "Máy đã xuất bán " + daysElapsed + " ngày, vượt quá thời hạn " + windowDays + " ngày đổi trả 1-đổi-1.";
        }

        long activeSoldInItem = orderItemSerialRepository.findByOrderItemIdWithSerial(orderItem.getId()).stream()
                .filter(s -> "SOLD".equals(s.getSerialStatus()))
                .count();

        BigDecimal unitRefund = calculateSingleUnitNetPaidAmount(order, orderItem);
        List<String> replacementSamples = targetStoreId != null
                ? productSerialRepository.findAvailableSerialsByStoreAndSku(targetStoreId, ps.getSku().getId())
                        .stream().map(ProductSerial::getSerialNumber).toList()
                : List.of();

        return ImeiRmaLookupDto.builder()
                .eligible(eligible)
                .ineligibilityReason(reason)
                .daysSinceSold(daysElapsed)
                .maxWindowDays(windowDays)
                .orderId(order.getId())
                .orderCode(order.getOrderCode())
                .orderChannel(order.getOrderChannel())
                .orderItemId(orderItem.getId())
                .orderItemQuantity(orderItem.getQuantity())
                .activeSoldSerialCount(activeSoldInItem)
                .estimatedSingleUnitRefundAmount(unitRefund)
                .serialId(ps.getId())
                .serialNumber(ps.getSerialNumber())
                .serialStatus(ps.getStatus())
                .skuId(ps.getSku().getId())
                .skuCode(ps.getSku().getSkuCode())
                .productName(ps.getSku().getProduct().getName())
                .skuName(ps.getSku().getName())
                .unitPrice(orderItem.getUnitPrice())
                .customerName(order.getCustomerName())
                .customerPhone(order.getCustomerPhone())
                .soldAt(ps.getSoldAt())
                .warrantyExpiresAt(ps.getWarrantyExpiresAt())
                .availableReplacementImeisAtStore(replacementSamples)
                .build();
    }

    @Transactional(readOnly = true)
    public List<RmaDto> listRmaRequests(User actor, Long requestedStoreId) {
        Long effectiveStoreId = storeScopeGuard.resolveEffectiveStoreId(actor, requestedStoreId);
        List<RmaRequest> list = effectiveStoreId != null
                ? rmaRequestRepository.findByStoreIdDetailed(effectiveStoreId)
                : rmaRequestRepository.findAllDetailed();
        if (list.isEmpty()) return List.of();
        Map<Long, Order> orderMap = new HashMap<>();
        for (Order o : orderRepository.findAllById(list.stream().map(RmaRequest::getOrderId).toList())) {
            orderMap.put(o.getId(), o);
        }
        return list.stream().map(r -> mapToDto(r, orderMap.get(r.getOrderId()))).toList();
    }

    /**
     * CN 39 Bước 2-6: Thực thi Đổi máy mới 1-đổi-1 hoặc Trả hàng hoàn tiền 1 phần theo đúng mã IMEI lỗi.
     */
    @Transactional
    public RmaDto executeRmaProcess(User actor, CreateRmaRequestInput req) {
        storeScopeGuard.requireStaffOrAdmin(actor);

        String defectiveImei = req.getDefectiveImei().trim();
        if (!ImeiValidator.is15Digits(defectiveImei)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_FORMAT",
                    "Mã IMEI chiếc máy lỗi phải gồm đúng 15 chữ số.");
        }

        String rmaType = req.getRmaType().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("EXCHANGE_SAME_SKU", "EXCHANGE_OTHER_SKU", "RETURN_REFUND").contains(rmaType)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RMA_TYPE",
                    "Phương án RMA chỉ chấp nhận EXCHANGE_SAME_SKU, EXCHANGE_OTHER_SKU hoặc RETURN_REFUND.");
        }

        ProductSerial defectiveSerial = productSerialRepository.findBySerialNumberForUpdate(defectiveImei)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "SERIAL_NOT_FOUND",
                        "Không tìm thấy mã IMEI '" + defectiveImei + "' trong hệ thống."));

        if (!"SOLD".equals(defectiveSerial.getStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "SERIAL_NOT_SOLD",
                    "Mã IMEI '" + defectiveImei + "' không ở trạng thái Đã bán (SOLD), không thể tiếp nhận đổi trả.");
        }

        OrderItemSerial defectiveItemSerial = orderItemSerialRepository.findBySerialNumberOrderByScannedAtDesc(defectiveImei)
                .stream()
                .filter(ois -> "SOLD".equals(ois.getSerialStatus()))
                .findFirst()
                .orElseThrow(() -> new AppException(HttpStatus.CONFLICT, "ORDER_SERIAL_RECORD_NOT_FOUND",
                        "Không tìm thấy bản ghi xuất bán hiệu lực trong đơn hàng cho IMEI '" + defectiveImei + "'."));

        Order lockedOrder = orderRepository.findByIdForUpdate(defectiveItemSerial.getOrderId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng gốc."));
        OrderItem orderItem = orderItemRepository.findById(defectiveItemSerial.getOrderItemId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy dòng sản phẩm gốc."));

        if (!"COMPLETED".equals(lockedOrder.getOrderStatus()) && !"RETURNED_RMA".equals(lockedOrder.getOrderStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_NOT_COMPLETED",
                    "Chỉ áp dụng đổi trả RMA cho các đơn hàng đã hoàn tất (COMPLETED).");
        }

        int windowDays = systemConfigService.getInt("RMA_EXCHANGE_WINDOW_DAYS", 30);
        Instant soldBase = lockedOrder.getCompletedAt() != null
                ? lockedOrder.getCompletedAt()
                : (defectiveSerial.getSoldAt() != null ? defectiveSerial.getSoldAt() : lockedOrder.getCreatedAt());
        long daysElapsed = Duration.between(soldBase, Instant.now()).toDays();
        if (daysElapsed > windowDays) {
            throw new AppException(HttpStatus.CONFLICT, "RMA_WINDOW_EXPIRED",
                    "Chiếc máy đã quá thời hạn " + windowDays + " ngày đổi trả 1-đổi-1 (" + daysElapsed + " ngày).");
        }

        Long handlingStoreId = actor.getRole() == Role.STAFF
                ? storeScopeGuard.requireTargetStoreId(actor, null)
                : (req.getStoreId() != null ? req.getStoreId() : (lockedOrder.getStore() != null ? lockedOrder.getStore().getId() : 1L));
        Store handlingStore = storeRepository.findById(handlingStoreId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh tiếp nhận bảo hành."));

        Instant now = Instant.now();
        String rmaCode = "RMA-" + LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).format(DATE_FMT)
                + "-" + String.format("%05d", (int) (Math.random() * 100_000));

        // BƯỚC 4 (CN 39): Giữ nguyên lịch sử IMEI lỗi trong order_item_serials & chuyển RETURNED_DEFECTIVE (không cộng vào available_quantity!)
        defectiveItemSerial.setSerialStatus("RETURNED_DEFECTIVE");
        defectiveSerial.setStatus("RETURNED_DEFECTIVE");
        defectiveSerial.setWarrantyStatus("VOIDED_BY_RMA");
        defectiveSerial.setCurrentStoreId(null);
        defectiveSerial.setNote("Thu hồi lỗi RMA " + rmaCode + ": " + req.getDefectReason().trim());

        StoreInventory currentReturnedStoreInv = storeInventoryRepository
                .findByStoreIdAndSkuIdForUpdate(handlingStoreId, defectiveSerial.getSku().getId())
                .orElse(null);
        inventoryTransactionRepository.save(InventoryTransaction.builder()
                .store(handlingStore)
                .sku(defectiveSerial.getSku())
                .transactionType("RMA_DEFECTIVE_RETURN")
                .quantityChange(0)
                .reservedChange(0)
                .transferHoldChange(0)
                .quantityAfter(currentReturnedStoreInv != null ? currentReturnedStoreInv.getQuantity() : 0)
                .reservedAfter(currentReturnedStoreInv != null ? currentReturnedStoreInv.getReservedQuantity() : 0)
                .referenceType("RMA")
                .referenceId(lockedOrder.getId())
                .performedByUserId(actor.getId())
                .note("Thu hồi máy lỗi IMEI " + defectiveImei + " vào kho lỗi chờ chuyển hãng (" + rmaCode + ")")
                .build());

        ProductSku replacementSku = null;
        ProductSerial replacementSerial = null;
        BigDecimal priceDiff = BigDecimal.ZERO;
        BigDecimal refundAmount = BigDecimal.ZERO;

        if ("EXCHANGE_SAME_SKU".equals(rmaType) || "EXCHANGE_OTHER_SKU".equals(rmaType)) {
            // BƯỚC 5 (CN 39): Xuất 01 máy mới đổi cho khách, kế thừa hạn bảo hành còn lại & gắn replaced_by_serial_id!
            if (req.getReplacementImei() == null || !ImeiValidator.is15Digits(req.getReplacementImei().trim())) {
                throw new AppException(HttpStatus.BAD_REQUEST, "REPLACEMENT_IMEI_REQUIRED",
                        "Vui lòng quét mã IMEI 15 chữ số của chiếc máy mới xuất đổi cho khách.");
            }
            String repImei = req.getReplacementImei().trim();
            if (repImei.equals(defectiveImei)) {
                throw new AppException(HttpStatus.BAD_REQUEST, "SAME_IMEI_SWAP",
                        "Mã IMEI máy mới không được trùng với mã IMEI máy lỗi vừa thu hồi.");
            }

            replacementSerial = productSerialRepository.findBySerialNumberForUpdate(repImei)
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "REPLACEMENT_SERIAL_NOT_FOUND",
                            "Mã IMEI máy thay thế '" + repImei + "' không tồn tại trong kho hệ thống."));

            if (!"IN_STOCK".equals(replacementSerial.getStatus()) || !handlingStoreId.equals(replacementSerial.getCurrentStoreId())) {
                throw new AppException(HttpStatus.CONFLICT, "REPLACEMENT_SERIAL_NOT_AVAILABLE",
                        "Mã IMEI máy thay thế '" + repImei + "' không có sẵn (IN_STOCK) tại kho " + handlingStore.getName() + ".");
            }

            replacementSku = replacementSerial.getSku();
            if ("EXCHANGE_SAME_SKU".equals(rmaType) && !replacementSku.getId().equals(defectiveSerial.getSku().getId())) {
                throw new AppException(HttpStatus.BAD_REQUEST, "REPLACEMENT_SKU_MISMATCH",
                        "Phương án 'Đổi máy cùng phiên bản' yêu cầu máy mới thuộc cùng SKU '" + defectiveSerial.getSku().getSkuCode() + "'.");
            }

            if ("EXCHANGE_OTHER_SKU".equals(rmaType)) {
                priceDiff = replacementSku.getSalePrice().subtract(orderItem.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
            }

            StoreInventory repInv = storeInventoryRepository.findByStoreIdAndSkuIdForUpdate(handlingStoreId, replacementSku.getId())
                    .orElseThrow(() -> new AppException(HttpStatus.CONFLICT, "Không tìm thấy tồn kho của máy thay thế."));
            if (repInv.getAvailableQuantity() < 1) {
                throw new AppException(HttpStatus.CONFLICT, "INSUFFICIENT_REPLACEMENT_STOCK",
                        "Tồn kho khả dụng của phiên bản máy đổi '" + replacementSku.getName() + "' tại chi nhánh hiện đã hết.");
            }

            int nextQty = repInv.getQuantity() - 1;
            repInv.setQuantity(nextQty);
            storeInventoryRepository.save(repInv);

            inventoryTransactionRepository.save(InventoryTransaction.builder()
                    .store(handlingStore)
                    .sku(replacementSku)
                    .transactionType("RMA_REPLACEMENT_ISSUE")
                    .quantityChange(-1)
                    .reservedChange(0)
                    .transferHoldChange(0)
                    .quantityAfter(nextQty)
                    .reservedAfter(repInv.getReservedQuantity())
                    .referenceType("RMA")
                    .referenceId(lockedOrder.getId())
                    .performedByUserId(actor.getId())
                    .note("Xuất 01 máy mới IMEI " + repImei + " đổi bảo hành RMA " + rmaCode)
                    .build());

            // Kế thừa hạn bảo hành điện tử còn lại của chiếc máy gốc
            Instant inheritedActivatedAt = defectiveSerial.getWarrantyActivatedAt() != null ? defectiveSerial.getWarrantyActivatedAt() : now;
            Instant inheritedExpiresAt = defectiveSerial.getWarrantyExpiresAt() != null
                    ? defectiveSerial.getWarrantyExpiresAt()
                    : now.atZone(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(12).toInstant();

            replacementSerial.setStatus("SOLD");
            replacementSerial.setCurrentStoreId(null);
            replacementSerial.setSoldStoreId(handlingStoreId);
            replacementSerial.setSoldToUserId(lockedOrder.getUserId());
            replacementSerial.setCustomerPhone(lockedOrder.getCustomerPhone());
            replacementSerial.setCustomerName(lockedOrder.getCustomerName());
            replacementSerial.setSoldAt(now);
            replacementSerial.setWarrantyMonths(defectiveSerial.getWarrantyMonths());
            replacementSerial.setWarrantyActivatedAt(inheritedActivatedAt);
            replacementSerial.setWarrantyExpiresAt(inheritedExpiresAt);
            replacementSerial.setWarrantyStatus("ACTIVE");
            replacementSerial.setNote("Xuất đổi bảo hành RMA " + rmaCode + " thay thế cho IMEI " + defectiveImei);
            productSerialRepository.save(replacementSerial);

            defectiveSerial.setReplacedBySerialId(replacementSerial.getId());
            defectiveItemSerial.setReplacedBySerialId(replacementSerial.getId());
            productSerialRepository.save(defectiveSerial);
            orderItemSerialRepository.save(defectiveItemSerial);

            orderItemSerialRepository.save(OrderItemSerial.builder()
                    .orderId(lockedOrder.getId())
                    .orderItemId(orderItem.getId())
                    .serial(replacementSerial)
                    .serialStatus("SOLD")
                    .scannedByStaffId(actor.getId())
                    .build());

            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(lockedOrder.getId())
                    .fromStatus(lockedOrder.getOrderStatus())
                    .toStatus(lockedOrder.getOrderStatus())
                    .changedByUserId(actor.getId())
                    .changeSource(actor.getRole().name())
                    .note("Hoàn tất đổi máy 1-đổi-1 (" + rmaCode + "): Thu hồi IMEI lỗi " + defectiveImei + " -> Xuất IMEI mới " + repImei)
                    .build());
        } else {
            // BƯỚC 6 (CN 39): Trả hàng hoàn tiền riêng cho chiếc máy lỗi (hỗ trợ trả 1 máy trong lô N máy!)
            productSerialRepository.save(defectiveSerial);
            orderItemSerialRepository.save(defectiveItemSerial);

            refundAmount = calculateSingleUnitNetPaidAmount(lockedOrder, orderItem);
            String prevStatus = lockedOrder.getOrderStatus();

            // Kiểm tra đơn còn bất kỳ sản phẩm hiệu lực nào không (các dòng phụ kiện hoặc N-1 máy còn lại vẫn đang SOLD)
            List<OrderItem> allItemsInOrder = orderItemRepository.findByOrderIdWithSku(lockedOrder.getId());
            List<OrderItemSerial> allSerialsInOrder = orderItemSerialRepository.findByOrderIdWithSerial(lockedOrder.getId());
            long remainingSoldSerials = allSerialsInOrder.stream()
                    .filter(s -> "SOLD".equals(s.getSerialStatus()))
                    .count();
            boolean hasNonSerialItems = allItemsInOrder.stream().anyMatch(i -> !Boolean.TRUE.equals(i.getRequiresSerial()));

            if (remainingSoldSerials == 0 && !hasNonSerialItems) {
                lockedOrder.setOrderStatus("RETURNED_RMA");
            }
            lockedOrder.setPaymentStatus("REFUND_PENDING");
            orderRepository.save(lockedOrder);

            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(lockedOrder.getId())
                    .fromStatus(prevStatus)
                    .toStatus(lockedOrder.getOrderStatus())
                    .changedByUserId(actor.getId())
                    .changeSource(actor.getRole().name())
                    .note("Thu hồi trả hàng hoàn tiền 01 máy lỗi IMEI " + defectiveImei + " (" + rmaCode
                            + ") — Số tiền hoàn đề xuất: " + refundAmount.toPlainString() + "đ (Chuyển REFUND_PENDING chờ Kế toán)")
                    .build());
        }

        RmaRequest savedRma = rmaRequestRepository.save(RmaRequest.builder()
                .rmaCode(rmaCode)
                .orderId(lockedOrder.getId())
                .orderItemId(orderItem.getId())
                .userId(lockedOrder.getUserId())
                .store(handlingStore)
                .handledByStaffId(actor.getId())
                .rmaType(rmaType)
                .returnedSku(defectiveSerial.getSku())
                .returnedSerial(defectiveSerial)
                .defectReason(req.getDefectReason().trim())
                .technicalAssessment(req.getTechnicalAssessment())
                .replacementSku(replacementSku)
                .replacementSerial(replacementSerial)
                .priceDifferenceAmount(priceDiff)
                .refundAmount(refundAmount)
                .status("COMPLETED")
                .completedAt(now)
                .build());

        notificationService.sendUserNotification(
                lockedOrder.getUserId(),
                "RMA_PROCESSED",
                "Biên bản xử lý đổi trả bảo hành: " + rmaCode,
                "RETURN_REFUND".equals(rmaType)
                        ? ("Đã tiếp nhận trả máy IMEI " + defectiveImei + ". Yêu cầu hoàn tiền " + refundAmount.setScale(0, RoundingMode.HALF_UP).toPlainString() + "đ đã chuyển Kế toán.")
                        : ("Đã đổi mới thành công máy IMEI " + defectiveImei + " sang máy mới IMEI " + replacementSerial.getSerialNumber() + "."),
                "/my-orders"
        );

        RmaRequest detailed = rmaRequestRepository.findByIdDetailed(savedRma.getId()).orElse(savedRma);
        return mapToDto(detailed, lockedOrder);
    }

    @Transactional(readOnly = true)
    public String renderPrintableRmaReceiptHtml(Long rmaId) {
        RmaRequest r = rmaRequestRepository.findByIdDetailed(rmaId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy biên bản RMA #" + rmaId));
        Order order = orderRepository.findById(r.getOrderId()).orElseThrow();
        RmaDto dto = mapToDto(r, order);

        String resolutionLine = "RETURN_REFUND".equals(dto.getRmaType())
                ? ("Trả hàng hoàn tiền chiếc máy lỗi — Số tiền hoàn: <b>" + TextFormatUtils.formatVnd(dto.getRefundAmount()) + " đ</b>")
                : ("Đổi máy mới chính hãng — Sản phẩm xuất đổi: <b>"
                        + TextFormatUtils.escapeHtml(dto.getReplacementProductName()) + " ("
                        + TextFormatUtils.escapeHtml(dto.getReplacementSkuName())
                        + ")</b> — IMEI mới: <b>" + TextFormatUtils.escapeHtml(dto.getReplacementImei()) + "</b>");

        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8"/>
                  <title>Biên bản Đổi trả Bảo hành %s</title>
                  <style>
                    body { font-family: Arial, sans-serif; margin: 24px; color: #0f172a; }
                    .sheet { max-width: 800px; margin: 0 auto; border: 1px solid #94a3b8; padding: 24px; }
                    h1 { text-align: center; font-size: 20px; margin: 0 0 6px; }
                    .box { border: 1px solid #cbd5e1; padding: 12px; margin-top: 12px; border-radius: 6px; font-size: 13px; line-height: 1.6; }
                    @media print { .no-print { display: none; } }
                  </style>
                </head>
                <body>
                  <div class="no-print" style="max-width:800px;margin:0 auto 12px">
                    <button onclick="window.print()" style="padding:8px 16px;background:#0f172a;color:#fff;border:none;border-radius:6px;cursor:pointer">In Biên Bản Bàn Giao RMA</button>
                  </div>
                  <div class="sheet">
                    <h1>BIÊN BẢN ĐỔI / TRẢ BẢO HÀNH 1-ĐỔI-1</h1>
                    <p style="text-align:center;margin:0">Mã biên bản: <b>%s</b> &nbsp;|&nbsp; Đơn hàng gốc: <b>%s</b></p>
                    <div class="box">
                      <b>Chi nhánh tiếp nhận:</b> %s<br/>
                      <b>Khách hàng:</b> %s — <b>SĐT:</b> %s
                    </div>
                    <div class="box">
                      <b>1. Thiết bị lỗi thu hồi:</b> %s (%s)<br/>
                      <b>Mã IMEI thu hồi:</b> <span style="font-family:monospace;font-weight:bold">%s</span><br/>
                      <b>Tình trạng lỗi nhà sản xuất:</b> %s<br/>
                      <b>Kết luận thẩm định kỹ thuật:</b> %s
                    </div>
                    <div class="box" style="background:#f8fafc">
                      <b>2. Phương án giải quyết:</b><br/>
                      %s
                    </div>
                    <div style="display:flex;justify-content:space-between;margin-top:36px;text-align:center;font-size:13px">
                      <div><b>Khách hàng xác nhận</b><br/><br/><br/>(Ký, ghi rõ họ tên)</div>
                      <div><b>Kỹ thuật viên thẩm định</b><br/><br/><br/>(Ký, ghi rõ họ tên)</div>
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(
                TextFormatUtils.escapeHtml(dto.getRmaCode()),
                TextFormatUtils.escapeHtml(dto.getRmaCode()),
                TextFormatUtils.escapeHtml(dto.getOrderCode()),
                TextFormatUtils.escapeHtml(dto.getStoreName()),
                TextFormatUtils.escapeHtml(order.getCustomerName()),
                TextFormatUtils.escapeHtml(order.getCustomerPhone()),
                TextFormatUtils.escapeHtml(dto.getReturnedProductName()),
                TextFormatUtils.escapeHtml(dto.getReturnedSkuName()),
                TextFormatUtils.escapeHtml(dto.getReturnedImei()),
                TextFormatUtils.escapeHtml(dto.getDefectReason()),
                TextFormatUtils.escapeHtml(dto.getTechnicalAssessment() != null
                        ? dto.getTechnicalAssessment()
                        : "Đủ điều kiện đổi trả 30 ngày"),
                resolutionLine
        );
    }

    private BigDecimal calculateSingleUnitNetPaidAmount(Order order, OrderItem item) {
        BigDecimal unitGross = item.getUnitPrice();
        if (order.getSubtotalAmount() != null && order.getSubtotalAmount().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal goodsNetAfterDiscounts = order.getTotalAmount().subtract(order.getShippingFee()).max(BigDecimal.ZERO);
            BigDecimal ratio = goodsNetAfterDiscounts.divide(order.getSubtotalAmount(), 6, RoundingMode.HALF_UP);
            return unitGross.multiply(ratio).setScale(2, RoundingMode.HALF_UP).min(order.getTotalAmount());
        }
        return unitGross.min(order.getTotalAmount());
    }

    private RmaDto mapToDto(RmaRequest r, Order order) {
        return RmaDto.builder()
                .id(r.getId())
                .rmaCode(r.getRmaCode())
                .orderId(r.getOrderId())
                .orderCode(order != null ? order.getOrderCode() : ("#" + r.getOrderId()))
                .orderPaymentStatus(order != null ? order.getPaymentStatus() : null)
                .orderItemId(r.getOrderItemId())
                .storeId(r.getStore().getId())
                .storeName(r.getStore().getName())
                .rmaType(r.getRmaType())
                .returnedProductName(r.getReturnedSku().getProduct().getName())
                .returnedSkuCode(r.getReturnedSku().getSkuCode())
                .returnedSkuName(r.getReturnedSku().getName())
                .returnedImei(r.getReturnedSerial() != null ? r.getReturnedSerial().getSerialNumber() : null)
                .replacementProductName(r.getReplacementSku() != null ? r.getReplacementSku().getProduct().getName() : null)
                .replacementSkuCode(r.getReplacementSku() != null ? r.getReplacementSku().getSkuCode() : null)
                .replacementSkuName(r.getReplacementSku() != null ? r.getReplacementSku().getName() : null)
                .replacementImei(r.getReplacementSerial() != null ? r.getReplacementSerial().getSerialNumber() : null)
                .defectReason(r.getDefectReason())
                .technicalAssessment(r.getTechnicalAssessment())
                .priceDifferenceAmount(r.getPriceDifferenceAmount())
                .refundAmount(r.getRefundAmount())
                .status(r.getStatus())
                .completedAt(r.getCompletedAt())
                .createdAt(r.getCreatedAt())
                .build();
    }
}
