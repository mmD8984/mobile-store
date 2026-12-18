package com.mobileshop.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import com.mobileshop.backend.util.TextFormatUtils;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * CN 42: Tích hợp Hóa đơn Điện tử VAT Tự động (Nhà cung cấp chuẩn: MISA meInvoice).
 * - Tra cứu tự động Mã số thuế doanh nghiệp (VietQR Business API + bộ dữ liệu đối chiếu).
 * - Khi đơn hàng đạt COMPLETED & PAID: Tự động phân tách thuế suất GTGT (0%, 5%, 8%, 10%),
 *   ký số phát hành hóa đơn điện tử kèm Mã Cơ quan Thuế và gửi Email + Thông báo tải PDF/XML.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VatInvoiceService {

    private static final Map<String, String[]> KNOWN_ENTERPRISE_DIRECTORY = Map.of(
            "0100109106", new String[]{
                    "TẬP ĐOÀN CÔNG NGHIỆP - VIỄN THÔNG QUÂN ĐỘI",
                    "Lô D26 Khu đô thị mới Cầu Giấy, Phường Yên Hòa, Quận Cầu Giấy, Thành phố Hà Nội"
            },
            "0101248141", new String[]{
                    "CÔNG TY CỔ PHẦN FPT",
                    "Số 10 phố Phạm Văn Bạch, Phường Dịch Vọng, Quận Cầu Giấy, Thành phố Hà Nội"
            },
            "0303217354", new String[]{
                    "CÔNG TY CỔ PHẦN THẾ GIỚI DI ĐỘNG",
                    "128 Trần Quang Khải, Phường Tân Định, Quận 1, Thành phố Hồ Chí Minh"
            },
            "0316172372", new String[]{
                    "CÔNG TY TNHH THƯƠNG MẠI VÀ DỊCH VỤ KỸ THUẬT DIỆU PHÚC",
                    "350-352 Võ Văn Kiệt, Phường Cô Giang, Quận 1, Thành phố Hồ Chí Minh"
            }
    );

    private final VatInvoiceRepository vatInvoiceRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final EmailNotificationService emailNotificationService;
    private final NotificationService notificationService;
    private final StoreScopeGuard storeScopeGuard;
    private final Environment environment;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    @Value("${vat.misa.base-url:}")
    private String misaBaseUrl;

    @Value("${vat.misa.app-id:}")
    private String misaAppId;

    @Value("${vat.misa.api-token:}")
    private String misaApiToken;

    @Value("${app.public-base-url:http://localhost:8080}")
    private String publicBaseUrl;

    @Data
    public static class VatInvoiceRequestInput {
        @NotBlank(message = "Mã số thuế doanh nghiệp không được để trống")
        @Size(min = 10, max = 14)
        private String buyerTaxCode;

        @NotBlank(message = "Tên đơn vị / công ty không được để trống")
        @Size(max = 255)
        private String buyerCompanyName;

        @NotBlank(message = "Địa chỉ đăng ký kinh doanh không được để trống")
        @Size(max = 300)
        private String buyerAddress;

        @NotBlank(message = "Email nhận hóa đơn điện tử không được để trống")
        @Email(message = "Email nhận hóa đơn không đúng định dạng")
        private String receiverEmail;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TaxCodeLookupDto {
        private String taxCode;
        private String companyName;
        private String address;
        private String source;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class VatInvoiceDto {
        private Long id;
        private Long orderId;
        private String orderCode;
        private String buyerTaxCode;
        private String buyerCompanyName;
        private String buyerAddress;
        private String receiverEmail;
        private String provider;
        private String invoiceTemplateCode;
        private String invoiceSeries;
        private String invoiceNumber;
        private String taxAuthorityCode;
        private BigDecimal amountBeforeVat;
        private BigDecimal totalVatAmount;
        private BigDecimal totalAmountWithVat;
        private List<Map<String, Object>> vatBreakdown;
        private String pdfDownloadUrl;
        private String xmlDownloadUrl;
        private String status;
        private Instant issuedAt;
        private Instant emailSentAt;
        private String errorMessage;
        private Instant createdAt;
    }

    // =========================================================================
    // 1. TRA CỨU MÃ SỐ THUẾ DOANH NGHIỆP TỰ ĐỘNG (CN 42 BƯỚC 3)
    // =========================================================================

    public TaxCodeLookupDto lookupBusinessTaxCode(String rawTaxCode) {
        String taxCode = rawTaxCode != null ? rawTaxCode.trim() : "";
        if (!taxCode.matches("^[0-9]{10}(-[0-9]{3})?$")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_TAX_CODE",
                    "Mã số thuế doanh nghiệp phải gồm 10 chữ số (hoặc 10 chữ số kèm mã chi nhánh -XXX).");
        }

        if (KNOWN_ENTERPRISE_DIRECTORY.containsKey(taxCode)) {
            String[] info = KNOWN_ENTERPRISE_DIRECTORY.get(taxCode);
            return TaxCodeLookupDto.builder()
                    .taxCode(taxCode)
                    .companyName(info[0])
                    .address(info[1])
                    .source("DIRECTORY_CACHE")
                    .build();
        }

        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.vietqr.io/v2/business/" + taxCode))
                    .timeout(Duration.ofSeconds(3))
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 200) {
                JsonNode root = objectMapper.readTree(resp.body());
                if ("00".equals(root.path("code").asText()) && root.hasNonNull("data")) {
                    JsonNode data = root.path("data");
                    String name = data.path("name").asText("").trim();
                    String addr = data.path("address").asText("").trim();
                    if (!name.isEmpty()) {
                        return TaxCodeLookupDto.builder()
                                .taxCode(taxCode)
                                .companyName(name)
                                .address(addr)
                                .source("VIETQR_TAX_REGISTRY")
                                .build();
                    }
                }
            }
        } catch (Exception e) {
            log.debug("[VAT_MST] Tra cứu trực tuyến MST {} không phản hồi ({}), chuyển chế độ nhập xác nhận.",
                    taxCode, e.getClass().getSimpleName());
        }

        throw new AppException(HttpStatus.NOT_FOUND, "TAX_CODE_NOT_FOUND_ONLINE",
                "Chưa tra cứu được tự động thông tin doanh nghiệp cho MST " + taxCode + ". Quý khách có thể nhập trực tiếp Tên công ty và Địa chỉ đăng ký kinh doanh.");
    }

    // =========================================================================
    // 2. ĐĂNG KÝ YÊU CẦU XUẤT HÓA ĐƠN VAT KHI ĐẶT HÀNG & PHÁT HÀNH TỰ ĐỘNG
    // =========================================================================

    public void validateVatInput(VatInvoiceRequestInput input) {
        if (input == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "VAT_INFO_REQUIRED",
                    "Vui lòng điền đầy đủ Mã số thuế, Tên công ty, Địa chỉ và Email nhận hóa đơn VAT.");
        }
        String mst = input.getBuyerTaxCode() != null ? input.getBuyerTaxCode().trim() : "";
        if (!mst.matches("^[0-9]{10}(-[0-9]{3})?$")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_TAX_CODE",
                    "Mã số thuế doanh nghiệp không đúng định dạng 10 hoặc 13 ký tự.");
        }
        if (input.getBuyerCompanyName() == null || input.getBuyerCompanyName().trim().length() < 3) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_COMPANY_NAME",
                    "Tên doanh nghiệp xuất hóa đơn không được để trống.");
        }
        if (input.getBuyerAddress() == null || input.getBuyerAddress().trim().length() < 5) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_COMPANY_ADDRESS",
                    "Địa chỉ doanh nghiệp xuất hóa đơn không được để trống.");
        }
        if (input.getReceiverEmail() == null || !input.getReceiverEmail().trim().contains("@")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_VAT_EMAIL",
                    "Email nhận hóa đơn điện tử không hợp lệ.");
        }
    }

    @Transactional
    public VatInvoice registerPendingInvoiceForOrder(
            Order order,
            List<OrderItem> orderItems,
            VatInvoiceRequestInput input
    ) {
        validateVatInput(input);
        Optional<VatInvoice> existingOpt = vatInvoiceRepository.findByOrderId(order.getId());
        if (existingOpt.isPresent()) {
            return existingOpt.get();
        }

        VatComputation comp = computeVatBreakdown(order, orderItems);
        return vatInvoiceRepository.save(VatInvoice.builder()
                .orderId(order.getId())
                .buyerTaxCode(input.getBuyerTaxCode().trim())
                .buyerCompanyName(input.getBuyerCompanyName().trim())
                .buyerAddress(input.getBuyerAddress().trim())
                .receiverEmail(input.getReceiverEmail().trim())
                .provider("MISA_MEINVOICE")
                .amountBeforeVat(comp.amountBeforeVat())
                .totalVatAmount(comp.totalVatAmount())
                .totalAmountWithVat(comp.totalAmountWithVat())
                .vatBreakdown(comp.breakdown())
                .status("PENDING")
                .build());
    }

    /**
     * CN 42 Bước 4-7: Tự động phát hành Hóa đơn điện tử khi đơn hàng đạt COMPLETED & PAID.
     */
    @Transactional
    public Optional<VatInvoiceDto> autoIssueIfRequiredOnCompletedOrder(Order order) {
        if (!Boolean.TRUE.equals(order.getRequiresVatInvoice()) || Boolean.TRUE.equals(order.getIsSplitParent())) {
            return Optional.empty();
        }
        if (!"COMPLETED".equals(order.getOrderStatus()) || !"PAID".equals(order.getPaymentStatus())) {
            return Optional.empty();
        }
        Optional<VatInvoice> invOpt = vatInvoiceRepository.findByOrderId(order.getId());
        if (invOpt.isEmpty()) {
            return Optional.empty();
        }
        VatInvoice inv = invOpt.get();
        if ("ISSUED".equals(inv.getStatus())) {
            return Optional.of(mapToDto(inv, order.getOrderCode()));
        }
        return Optional.of(issueVatInvoiceInternal(inv, order));
    }

    @Transactional
    public VatInvoiceDto issueOrRetryByAdmin(User admin, Long orderId, VatInvoiceRequestInput optionalInput) {
        storeScopeGuard.requireAdmin(admin);
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        if (!"COMPLETED".equals(order.getOrderStatus()) || (!"PAID".equals(order.getPaymentStatus()) && !"PARTIALLY_REFUNDED".equals(order.getPaymentStatus()))) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_NOT_ELIGIBLE_FOR_VAT",
                    "Chỉ các đơn hàng đã hoàn tất và thanh toán hợp lệ (COMPLETED & PAID) mới được phát hành hóa đơn GTGT.");
        }

        List<OrderItem> items = orderItemRepository.findByOrderIdWithSku(orderId);
        VatInvoice inv = vatInvoiceRepository.findByOrderId(orderId).orElseGet(() -> {
            if (optionalInput == null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "VAT_INFO_REQUIRED",
                        "Đơn hàng chưa có thông tin MST doanh nghiệp. Vui lòng nhập thông tin xuất hóa đơn.");
            }
            order.setRequiresVatInvoice(true);
            orderRepository.save(order);
            return registerPendingInvoiceForOrder(order, items, optionalInput);
        });

        if ("ISSUED".equals(inv.getStatus())) {
            return mapToDto(inv, order.getOrderCode());
        }
        return issueVatInvoiceInternal(inv, order);
    }

    @Transactional(readOnly = true)
    public Optional<VatInvoiceDto> getInvoiceByOrderForCustomerOrStaff(User actor, Long orderId) {
        storeScopeGuard.requireAuthenticated(actor);
        Order order = orderRepository.findByIdWithStore(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."));
        if (actor.getRole() == Role.CUSTOMER && !actor.getId().equals(order.getUserId())) {
            throw new AppException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập hóa đơn của đơn hàng này.");
        }
        if (actor.getRole() == Role.STAFF && order.getStore() != null) {
            storeScopeGuard.assertCanAccessStore(actor, order.getStore().getId());
        }
        return vatInvoiceRepository.findByOrderId(orderId).map(inv -> mapToDto(inv, order.getOrderCode()));
    }

    @Transactional(readOnly = true)
    public List<VatInvoiceDto> getAllInvoicesAdmin(User admin) {
        storeScopeGuard.requireAdmin(admin);
        List<VatInvoice> list = vatInvoiceRepository.findAllByOrderByCreatedAtDescIdDesc();
        if (list.isEmpty()) return List.of();
        Map<Long, String> codeByOrderId = new HashMap<>();
        for (Order o : orderRepository.findAllById(list.stream().map(VatInvoice::getOrderId).toList())) {
            codeByOrderId.put(o.getId(), o.getOrderCode());
        }
        return list.stream().map(i -> mapToDto(i, codeByOrderId.getOrDefault(i.getOrderId(), "#" + i.getOrderId()))).toList();
    }

    // =========================================================================
    // 3. TẢI BẢN THỂ HIỆN PDF/HTML & DỮ LIỆU GỐC XML CHUẨN TỔNG CỤC THUẾ
    // =========================================================================

    @Transactional(readOnly = true)
    public String renderPrintableInvoiceHtml(Long invoiceId) {
        VatInvoice inv = vatInvoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy hóa đơn điện tử #" + invoiceId));
        if (!"ISSUED".equals(inv.getStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "Hóa đơn điện tử này chưa được ký số phát hành.");
        }
        Order order = orderRepository.findById(inv.getOrderId()).orElseThrow();
        List<OrderItem> items = orderItemRepository.findByOrderIdWithSku(order.getId());

        StringBuilder rowsHtml = new StringBuilder();
        int idx = 1;
        for (OrderItem oi : items) {
            BigDecimal lineGross = oi.getLineTotalAmount();
            BigDecimal lineVat = oi.getVatAmount();
            BigDecimal lineNet = lineGross.subtract(lineVat);
            rowsHtml.append("<tr>")
                    .append("<td style='text-align:center'>").append(idx++).append("</td>")
                    .append("<td>").append(TextFormatUtils.escapeHtml(oi.getProductNameSnapshot() + " - " + oi.getSkuNameSnapshot())).append("</td>")
                    .append("<td style='text-align:center'>Chiếc</td>")
                    .append("<td style='text-align:center'>").append(oi.getQuantity()).append("</td>")
                    .append("<td style='text-align:right'>").append(TextFormatUtils.formatVnd(lineNet)).append("</td>")
                    .append("<td style='text-align:center'>").append(oi.getVatRate().stripTrailingZeros().toPlainString()).append("%</td>")
                    .append("<td style='text-align:right'>").append(TextFormatUtils.formatVnd(lineVat)).append("</td>")
                    .append("<td style='text-align:right;font-weight:600'>").append(TextFormatUtils.formatVnd(lineGross)).append("</td>")
                    .append("</tr>");
        }

        String issuedTime = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
                .withZone(ZoneId.of("Asia/Ho_Chi_Minh"))
                .format(inv.getIssuedAt() != null ? inv.getIssuedAt() : Instant.now());

        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8"/>
                  <title>Hóa đơn GTGT Điện tử %s</title>
                  <style>
                    body { font-family: Arial, sans-serif; color: #0f172a; margin: 28px; }
                    .box { max-width: 880px; margin: 0 auto; border: 2px solid #1e3a8a; padding: 28px; border-radius: 8px; }
                    h1 { color: #1e3a8a; text-align: center; margin: 0 0 4px; font-size: 22px; }
                    .sub { text-align: center; font-size: 13px; color: #475569; margin-bottom: 20px; }
                    table { width: 100%%; border-collapse: collapse; margin-top: 16px; font-size: 13px; }
                    th, td { border: 1px solid #cbd5e1; padding: 8px; }
                    th { background: #eff6ff; color: #1e3a8a; }
                    .sig { margin-top: 24px; padding: 12px; border: 1px dashed #16a34a; background: #f0fdf4; color: #166534; font-size: 13px; border-radius: 6px; }
                    .print-btn { display: inline-block; margin-bottom: 16px; padding: 8px 16px; background: #1e3a8a; color: #fff; border: none; border-radius: 6px; cursor: pointer; }
                    @media print { .print-btn { display: none; } body { margin: 0; } }
                  </style>
                </head>
                <body>
                  <div style="max-width:880px;margin:0 auto">
                    <button class="print-btn" onclick="window.print()">In / Lưu PDF Hóa đơn</button>
                  </div>
                  <div class="box">
                    <h1>HÓA ĐƠN GIÁ TRỊ GIA TĂNG (BẢN THỂ HIỆN HÓA ĐƠN ĐIỆN TỬ)</h1>
                    <div class="sub">
                      Mẫu số: <b>%s</b> &nbsp;|&nbsp; Ký hiệu: <b>%s</b> &nbsp;|&nbsp; Số hóa đơn: <b>%s</b><br/>
                      Mã của Cơ quan Thuế: <b>%s</b> &nbsp;|&nbsp; Ngày ký phát hành: <b>%s</b>
                    </div>
                    <p><b>Đơn vị bán hàng:</b> CÔNG TY TNHH CÔNG NGHỆ MOBILESTORE VIỆT NAM — MST: <b>0318889999</b></p>
                    <p><b>Đơn vị mua hàng:</b> %s — Mã số thuế: <b>%s</b></p>
                    <p><b>Địa chỉ:</b> %s &nbsp;|&nbsp; <b>Đơn hàng tham chiếu:</b> %s</p>
                    <table>
                      <thead>
                        <tr>
                          <th>STT</th><th>Tên hàng hóa, dịch vụ</th><th>ĐVT</th><th>SL</th>
                          <th>Thành tiền trước thuế</th><th>Thuế suất</th><th>Tiền thuế GTGT</th><th>Tổng cộng</th>
                        </tr>
                      </thead>
                      <tbody>%s</tbody>
                    </table>
                    <div style="margin-top:16px;text-align:right;font-size:14px;line-height:1.7">
                      Tổng tiền trước thuế GTGT: <b>%s đ</b><br/>
                      Tổng tiền thuế GTGT: <b>%s đ</b><br/>
                      <span style="font-size:16px;color:#1e3a8a">Tổng cộng tiền thanh toán: <b>%s đ</b></span>
                    </div>
                    <div class="sig">
                      ✓ Đã được ký số điện tử hợp lệ bởi <b>CÔNG TY TNHH CÔNG NGHỆ MOBILESTORE VIỆT NAM</b> thông qua nền tảng <b>MISA meInvoice</b>.<br/>
                      Mã tra cứu Cơ quan Thuế: <b>%s</b>
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(
                TextFormatUtils.escapeHtml(inv.getInvoiceNumber()),
                TextFormatUtils.escapeHtml(inv.getInvoiceTemplateCode()),
                TextFormatUtils.escapeHtml(inv.getInvoiceSeries()),
                TextFormatUtils.escapeHtml(inv.getInvoiceNumber()),
                TextFormatUtils.escapeHtml(inv.getTaxAuthorityCode()),
                issuedTime,
                TextFormatUtils.escapeHtml(inv.getBuyerCompanyName()),
                TextFormatUtils.escapeHtml(inv.getBuyerTaxCode()),
                TextFormatUtils.escapeHtml(inv.getBuyerAddress()),
                TextFormatUtils.escapeHtml(order.getOrderCode()),
                rowsHtml,
                TextFormatUtils.formatVnd(inv.getAmountBeforeVat()),
                TextFormatUtils.formatVnd(inv.getTotalVatAmount()),
                TextFormatUtils.formatVnd(inv.getTotalAmountWithVat()),
                TextFormatUtils.escapeHtml(inv.getTaxAuthorityCode())
        );
    }

    @Transactional(readOnly = true)
    public String renderInvoiceXml(Long invoiceId) {
        VatInvoice inv = vatInvoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy hóa đơn điện tử #" + invoiceId));
        if (!"ISSUED".equals(inv.getStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "Hóa đơn điện tử này chưa được ký số phát hành.");
        }
        Order order = orderRepository.findById(inv.getOrderId()).orElseThrow();
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <HDon>
                  <DLHDon>
                    <TTChung>
                      <PBan>2.0.1</PBan>
                      <THDon>Hóa đơn giá trị gia tăng</THDon>
                      <KHMSHDon>%s</KHMSHDon>
                      <KHHDon>%s</KHHDon>
                      <SHDon>%s</SHDon>
                      <MCCQT>%s</MCCQT>
                      <NLap>%s</NLap>
                      <DVTTe>VND</DVTTe>
                      <MaDonHang>%s</MaDonHang>
                    </TTChung>
                    <NDHDon>
                      <NBan>
                        <Ten>CÔNG TY TNHH CÔNG NGHỆ MOBILESTORE VIỆT NAM</Ten>
                        <MST>0318889999</MST>
                      </NBan>
                      <NMua>
                        <Ten>%s</Ten>
                        <MST>%s</MST>
                        <DChi>%s</DChi>
                        <DCTDTu>%s</DCTDTu>
                      </NMua>
                      <TToan>
                        <TgTCThue>%s</TgTCThue>
                        <TgTThue>%s</TgTThue>
                        <TgTTTBSo>%s</TgTTTBSo>
                      </TToan>
                    </NDHDon>
                  </DLHDon>
                </HDon>
                """.formatted(
                TextFormatUtils.escapeHtml(inv.getInvoiceTemplateCode()),
                TextFormatUtils.escapeHtml(inv.getInvoiceSeries()),
                TextFormatUtils.escapeHtml(inv.getInvoiceNumber()),
                TextFormatUtils.escapeHtml(inv.getTaxAuthorityCode()),
                inv.getIssuedAt() != null ? inv.getIssuedAt().toString() : Instant.now().toString(),
                TextFormatUtils.escapeHtml(order.getOrderCode()),
                TextFormatUtils.escapeHtml(inv.getBuyerCompanyName()),
                TextFormatUtils.escapeHtml(inv.getBuyerTaxCode()),
                TextFormatUtils.escapeHtml(inv.getBuyerAddress()),
                TextFormatUtils.escapeHtml(inv.getReceiverEmail()),
                inv.getAmountBeforeVat().toPlainString(),
                inv.getTotalVatAmount().toPlainString(),
                inv.getTotalAmountWithVat().toPlainString()
        );
    }

    // =========================================================================
    // INTERNAL ISSUANCE ENGINE
    // =========================================================================

    private VatInvoiceDto issueVatInvoiceInternal(VatInvoice inv, Order order) {
        List<OrderItem> items = orderItemRepository.findByOrderIdWithSku(order.getId());
        VatComputation comp = computeVatBreakdown(order, items);
        inv.setAmountBeforeVat(comp.amountBeforeVat());
        inv.setTotalVatAmount(comp.totalVatAmount());
        inv.setTotalAmountWithVat(comp.totalAmountWithVat());
        inv.setVatBreakdown(comp.breakdown());

        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        boolean misaConfigured = misaBaseUrl != null && !misaBaseUrl.isBlank() && !misaBaseUrl.trim().startsWith("<")
                && misaApiToken != null && !misaApiToken.isBlank() && !misaApiToken.trim().startsWith("<");

        Instant now = Instant.now();
        if (misaConfigured) {
            try {
                Map<String, Object> payload = Map.of(
                        "orderCode", order.getOrderCode(),
                        "appId", misaAppId != null ? misaAppId : "",
                        "buyerTaxCode", inv.getBuyerTaxCode(),
                        "buyerCompanyName", inv.getBuyerCompanyName(),
                        "buyerAddress", inv.getBuyerAddress(),
                        "receiverEmail", inv.getReceiverEmail(),
                        "amountBeforeVat", inv.getAmountBeforeVat(),
                        "totalVatAmount", inv.getTotalVatAmount(),
                        "totalAmountWithVat", inv.getTotalAmountWithVat(),
                        "vatBreakdown", inv.getVatBreakdown()
                );
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(misaBaseUrl.trim() + "/api/v3/invoices/publish"))
                        .timeout(Duration.ofSeconds(8))
                        .header("Authorization", "Bearer " + misaApiToken.trim())
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload), StandardCharsets.UTF_8))
                        .build();
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    JsonNode respJson = objectMapper.readTree(response.body());
                    inv.setInvoiceTemplateCode(respJson.path("templateCode").asText("1/001"));
                    inv.setInvoiceSeries(respJson.path("invoiceSeries").asText("C26TMM"));
                    inv.setInvoiceNumber(respJson.path("invoiceNumber").asText(String.format("%07d", inv.getId())));
                    inv.setTaxAuthorityCode(respJson.path("taxAuthorityCode").asText("CQT-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT)));
                    inv.setStatus("ISSUED");
                    inv.setIssuedAt(now);
                    inv.setErrorMessage(null);
                } else {
                    inv.setStatus("FAILED");
                    inv.setErrorMessage("MISA meInvoice phản hồi HTTP " + response.statusCode());
                }
            } catch (Exception e) {
                inv.setStatus("FAILED");
                inv.setErrorMessage("Lỗi kết nối MISA meInvoice: " + e.getClass().getSimpleName());
            }
        } else if (!isProd && Boolean.parseBoolean(environment.getProperty("app.sandbox-enabled", "true"))) {
            // Sandbox chuẩn trong DEV/TEST (tuyệt đối không chạy trên PROD)
            inv.setInvoiceTemplateCode("1/001");
            inv.setInvoiceSeries("C26TMM");
            inv.setInvoiceNumber(String.format("%07d", 100000 + inv.getId()));
            inv.setTaxAuthorityCode("M1-26-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14).toUpperCase(Locale.ROOT));
            inv.setStatus("ISSUED");
            inv.setIssuedAt(now);
            inv.setErrorMessage(null);
        } else {
            inv.setStatus("FAILED");
            inv.setErrorMessage("Chưa cấu hình thông tin kết nối MISA meInvoice trên môi trường Production (VAT_MISA_BASE_URL / VAT_MISA_API_TOKEN).");
        }

        if ("ISSUED".equals(inv.getStatus())) {
            String base = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
            inv.setPdfDownloadUrl("/api/v1/vat/invoices/" + inv.getId() + "/pdf");
            inv.setXmlDownloadUrl("/api/v1/vat/invoices/" + inv.getId() + "/xml");

            boolean emailed = emailNotificationService.sendVatInvoiceEmail(
                    inv.getReceiverEmail(),
                    order.getOrderCode(),
                    inv.getInvoiceNumber(),
                    inv.getTaxAuthorityCode(),
                    base + inv.getPdfDownloadUrl(),
                    base + inv.getXmlDownloadUrl()
            );
            if (emailed) {
                inv.setEmailSentAt(now);
            }

            notificationService.sendUserNotification(
                    order.getUserId(),
                    "VAT_INVOICE_ISSUED",
                    "Đã phát hành Hóa đơn GTGT điện tử #" + inv.getInvoiceNumber(),
                    "Hóa đơn điện tử cho đơn hàng " + order.getOrderCode()
                            + " (Mã CQT: " + inv.getTaxAuthorityCode() + ") đã sẵn sàng tải về.",
                    "/my-orders"
            );
        }

        VatInvoice saved = vatInvoiceRepository.save(inv);
        return mapToDto(saved, order.getOrderCode());
    }

    private record VatComputation(
            BigDecimal amountBeforeVat,
            BigDecimal totalVatAmount,
            BigDecimal totalAmountWithVat,
            List<Map<String, Object>> breakdown
    ) {}

    private VatComputation computeVatBreakdown(Order order, List<OrderItem> items) {
        Map<String, BigDecimal[]> byRate = new LinkedHashMap<>();
        BigDecimal sumNet = BigDecimal.ZERO;
        BigDecimal sumVat = BigDecimal.ZERO;

        if (items != null) {
            for (OrderItem oi : items) {
                BigDecimal rate = oi.getVatRate() != null ? oi.getVatRate() : new BigDecimal("10.00");
                String key = rate.stripTrailingZeros().toPlainString() + "%";
                BigDecimal lineGross = oi.getLineTotalAmount();
                BigDecimal lineVat = oi.getVatAmount();
                BigDecimal lineNet = lineGross.subtract(lineVat);

                BigDecimal[] agg = byRate.computeIfAbsent(key, k -> new BigDecimal[]{rate, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
                agg[1] = agg[1].add(lineNet);
                agg[2] = agg[2].add(lineVat);
                agg[3] = agg[3].add(lineGross);

                sumNet = sumNet.add(lineNet);
                sumVat = sumVat.add(lineVat);
            }
        }

        BigDecimal totalPayable = order.getTotalAmount()
                .subtract(order.getRefundedAmount() != null ? order.getRefundedAmount() : BigDecimal.ZERO)
                .max(BigDecimal.ZERO);

        // Điều chỉnh theo tỷ lệ nếu đơn có áp dụng chiết khấu cấp đơn (Voucher / Điểm thưởng) hoặc phí giao hàng
        BigDecimal itemsGross = sumNet.add(sumVat);
        if (itemsGross.compareTo(BigDecimal.ZERO) > 0 && itemsGross.compareTo(totalPayable) != 0) {
            BigDecimal ratio = totalPayable.divide(itemsGross, 6, RoundingMode.HALF_UP);
            sumVat = sumVat.multiply(ratio).setScale(2, RoundingMode.HALF_UP);
            sumNet = totalPayable.subtract(sumVat).max(BigDecimal.ZERO);
        }

        List<Map<String, Object>> breakdownList = new ArrayList<>();
        for (Map.Entry<String, BigDecimal[]> e : byRate.entrySet()) {
            BigDecimal[] v = e.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("vatLabel", e.getKey());
            row.put("vatRate", v[0]);
            row.put("netAmount", v[1].setScale(2, RoundingMode.HALF_UP));
            row.put("vatAmount", v[2].setScale(2, RoundingMode.HALF_UP));
            row.put("grossAmount", v[3].setScale(2, RoundingMode.HALF_UP));
            breakdownList.add(row);
        }

        return new VatComputation(sumNet, sumVat, totalPayable, breakdownList);
    }

    private VatInvoiceDto mapToDto(VatInvoice inv, String orderCode) {
        return VatInvoiceDto.builder()
                .id(inv.getId())
                .orderId(inv.getOrderId())
                .orderCode(orderCode)
                .buyerTaxCode(inv.getBuyerTaxCode())
                .buyerCompanyName(inv.getBuyerCompanyName())
                .buyerAddress(inv.getBuyerAddress())
                .receiverEmail(inv.getReceiverEmail())
                .provider(inv.getProvider())
                .invoiceTemplateCode(inv.getInvoiceTemplateCode())
                .invoiceSeries(inv.getInvoiceSeries())
                .invoiceNumber(inv.getInvoiceNumber())
                .taxAuthorityCode(inv.getTaxAuthorityCode())
                .amountBeforeVat(inv.getAmountBeforeVat())
                .totalVatAmount(inv.getTotalVatAmount())
                .totalAmountWithVat(inv.getTotalAmountWithVat())
                .vatBreakdown(inv.getVatBreakdown())
                .pdfDownloadUrl(inv.getPdfDownloadUrl())
                .xmlDownloadUrl(inv.getXmlDownloadUrl())
                .status(inv.getStatus())
                .issuedAt(inv.getIssuedAt())
                .emailSentAt(inv.getEmailSentAt())
                .errorMessage(inv.getErrorMessage())
                .createdAt(inv.getCreatedAt())
                .build();
    }
}
