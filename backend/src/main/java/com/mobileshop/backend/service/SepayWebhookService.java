package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dịch vụ Tiếp nhận & Xử lý Tự động Biến động Số dư Ngân hàng qua SePay Webhook:
 * - Xác thực hằng thời gian header Authorization: Apikey <SEPAY_WEBHOOK_API_KEY>.
 * - Kiểm tra chặt giao dịch tiền vào (transferType = in), đúng ngân hàng (gateway) & đúng tài khoản/VA nhận tiền.
 * - Bóc tách mã đơn hàng (ORD / CNC / POS, kể cả khi ngân hàng xóa dấu '-') theo quy tắc SePay.
 * - Mở rộng xử lý cả Phương thức 1 (VIETQR) và Phương thức 4 (CLICK_AND_COLLECT + COD: Nhận tại cửa hàng).
 * - Khóa dòng Pessimistic Lock + Chống thông báo lặp (Idempotency) + Lưu vét đối soát toàn bộ webhook vào sepay_webhook_events.
 * - Khớp chính xác từng đồng (transferAmount == totalAmount); từ chối mở lại/đánh dấu PAID cho đơn đã hủy hoặc hết hạn 24h.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SepayWebhookService {

    private static final Pattern ORDER_CODE_PATTERN = Pattern.compile(
            "(?i)(ORD|CNC|POS)[-\\s]?(\\d{8})[-\\s]?(\\d{6})(?:[-\\s]?S(\\d+))?"
    );

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final SepayWebhookEventRepository sepayWebhookEventRepository;
    private final UserRepository userRepository;
    private final OrderService orderService;
    private final PosService posService;
    private final NotificationService notificationService;

    @Value("${sepay.webhook-api-key:}")
    private String configuredApiKey;

    @Value("${vietqr.bank-id:BIDV}")
    private String configuredBankId;

    @Value("${vietqr.account-no:}")
    private String configuredAccountNo;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SepayWebhookResponse {
        private boolean success;
        private String resolution;
        private String orderCode;
        private String orderStatus;
        private String paymentStatus;
        private Boolean idempotentDuplicate;
    }

    @Transactional
    public SepayWebhookResponse processWebhook(String authorizationHeader, Map<String, Object> payload) {
        verifyAuthorizationHeader(authorizationHeader);

        if (payload == null || payload.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "EMPTY_SEPAY_PAYLOAD",
                    "Gói tin Webhook SePay không được để trống.");
        }

        String transferType = asString(payload.get("transferType"));
        if (!"in".equalsIgnoreCase(transferType)) {
            return SepayWebhookResponse.builder()
                    .success(true)
                    .resolution("IGNORED_NON_INBOUND_TRANSFER")
                    .idempotentDuplicate(false)
                    .build();
        }

        String gatewayTxId = extractGatewayTransactionId(payload);
        String sepayId = asString(payload.get("id"));
        String gatewayBank = asString(payload.get("gateway"));
        String accountNumber = asString(payload.get("accountNumber"));
        String subAccount = asString(payload.get("subAccount"));
        String rawContent = firstNonBlank(
                asString(payload.get("content")),
                asString(payload.get("description")),
                asString(payload.get("code"))
        );
        BigDecimal transferAmountBd = extractTransferAmount(payload);
        long paidAmountVnd = transferAmountBd.setScale(0, RoundingMode.HALF_UP).longValue();
        Map<String, Object> rawJson = new LinkedHashMap<>(payload);
        String matchedOrderCode = extractNormalizedOrderCode(payload);

        // Kiểm tra đúng ngân hàng & tài khoản nhận tiền cấu hình trên hệ thống (BIDV VA)
        if (!isMatchingReceivingAccount(gatewayBank, accountNumber, subAccount)) {
            if (sepayWebhookEventRepository.existsByGatewayTransactionId(gatewayTxId)) {
                return SepayWebhookResponse.builder()
                        .success(true)
                        .resolution("IDEMPOTENT_DUPLICATE")
                        .orderCode(matchedOrderCode)
                        .idempotentDuplicate(true)
                        .build();
            }
            String note = String.format(
                    "Webhook không khớp ngân hàng/tài khoản nhận cấu hình (%s | VA/TK: %s/%s).",
                    gatewayBank, subAccount, accountNumber
            );
            log.warn("[SEPAY_ACCOUNT_MISMATCH] GD {}: {}", gatewayTxId, note);
            saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                    transferAmountBd, rawContent, matchedOrderCode, null, "ACCOUNT_MISMATCH_IGNORED", note, rawJson);
            notifyAllAdmins(
                    "SEPAY_ACCOUNT_MISMATCH",
                    "[ĐỐI SOÁT] Webhook SePay lệch tài khoản nhận (" + gatewayTxId + ")",
                    note + " Số tiền: " + paidAmountVnd + "đ. Nội dung: " + rawContent,
                    "/admin/orders"
            );
            return SepayWebhookResponse.builder()
                    .success(true)
                    .resolution("ACCOUNT_MISMATCH_IGNORED")
                    .orderCode(matchedOrderCode)
                    .idempotentDuplicate(false)
                    .build();
        }

        if (matchedOrderCode == null) {
            if (sepayWebhookEventRepository.existsByGatewayTransactionId(gatewayTxId)) {
                return SepayWebhookResponse.builder()
                        .success(true)
                        .resolution("IDEMPOTENT_DUPLICATE")
                        .idempotentDuplicate(true)
                        .build();
            }
            String note = "Giao dịch tiền vào không chứa mã đơn hàng hợp lệ (ORD/CNC/POS).";
            log.info("[SEPAY_WEBHOOK] GD {}: {}", gatewayTxId, note);
            saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                    transferAmountBd, rawContent, null, null, "UNMATCHED_ORDER_CODE", note, rawJson);
            notifyAllAdmins(
                    "SEPAY_UNMATCHED_ORDER",
                    "[ĐỐI SOÁT] Chuyển khoản không khớp mã đơn hàng (" + gatewayTxId + ")",
                    "Nhận " + paidAmountVnd + "đ nhưng nội dung không chứa mã đơn hợp lệ: " + rawContent,
                    "/admin/orders"
            );
            return SepayWebhookResponse.builder()
                    .success(true)
                    .resolution("UNMATCHED_ORDER_CODE")
                    .idempotentDuplicate(false)
                    .build();
        }

        Optional<Order> lockedOrderOpt = orderRepository.findByOrderCodeForUpdate(matchedOrderCode);
        if (lockedOrderOpt.isEmpty()) {
            if (sepayWebhookEventRepository.existsByGatewayTransactionId(gatewayTxId)) {
                return SepayWebhookResponse.builder()
                        .success(true)
                        .resolution("IDEMPOTENT_DUPLICATE")
                        .orderCode(matchedOrderCode)
                        .idempotentDuplicate(true)
                        .build();
            }
            String note = "Mã đơn " + matchedOrderCode + " bóc tách từ giao dịch không tồn tại trong hệ thống.";
            log.warn("[SEPAY_WEBHOOK] GD {}: {}", gatewayTxId, note);
            saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                    transferAmountBd, rawContent, matchedOrderCode, null, "ORDER_NOT_FOUND", note, rawJson);
            notifyAllAdmins(
                    "SEPAY_ORDER_NOT_FOUND",
                    "[ĐỐI SOÁT] Mã đơn " + matchedOrderCode + " không tồn tại (" + gatewayTxId + ")",
                    "Nhận " + paidAmountVnd + "đ cho mã " + matchedOrderCode + " nhưng không tìm thấy đơn hàng.",
                    "/admin/orders"
            );
            return SepayWebhookResponse.builder()
                    .success(true)
                    .resolution("ORDER_NOT_FOUND")
                    .orderCode(matchedOrderCode)
                    .idempotentDuplicate(false)
                    .build();
        }

        Order lockedOrder = lockedOrderOpt.get();

        // Kiểm tra chống xử lý lặp dưới khóa dòng Pessimistic Lock (Idempotency)
        if (paymentTransactionRepository.findByGatewayTransactionId(gatewayTxId).isPresent()
                || sepayWebhookEventRepository.existsByGatewayTransactionId(gatewayTxId)) {
            log.info("[SEPAY_IDEMPOTENT] Bỏ qua thông báo Webhook SePay lặp lại gatewayTransactionId={} cho đơn {}",
                    gatewayTxId, lockedOrder.getOrderCode());
            return SepayWebhookResponse.builder()
                    .success(true)
                    .resolution("IDEMPOTENT_DUPLICATE")
                    .orderCode(lockedOrder.getOrderCode())
                    .orderStatus(lockedOrder.getOrderStatus())
                    .paymentStatus(lockedOrder.getPaymentStatus())
                    .idempotentDuplicate(true)
                    .build();
        }

        boolean isMethod1VietQr = "VIETQR".equals(lockedOrder.getPaymentMethod());
        boolean isMethod4PayAtStore = OrderService.isClickAndCollectPayAtStore(lockedOrder);
        if (!isMethod1VietQr && !isMethod4PayAtStore) {
            String note = "Đơn hàng " + lockedOrder.getOrderCode() + " sử dụng phương thức "
                    + lockedOrder.getPaymentMethod() + " (" + lockedOrder.getOrderChannel()
                    + "), không thuộc đối tượng đối chiếu VietQR/SePay.";
            log.warn("[SEPAY_INELIGIBLE_METHOD] GD {}: {}", gatewayTxId, note);
            paymentTransactionRepository.save(PaymentTransaction.builder()
                    .orderId(lockedOrder.getId())
                    .transactionCode("TX-RECON-" + lockedOrder.getOrderCode() + "-" + (System.currentTimeMillis() % 1000000))
                    .paymentProvider("SEPAY")
                    .amount(BigDecimal.valueOf(paidAmountVnd))
                    .status("FAILED")
                    .gatewayTransactionId(gatewayTxId)
                    .ipnSignatureVerified(true)
                    .rawCallbackPayload(rawJson)
                    .build());
            saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                    transferAmountBd, rawContent, matchedOrderCode, lockedOrder.getId(),
                    "INELIGIBLE_PAYMENT_METHOD", note, rawJson);
            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(lockedOrder.getId())
                    .fromStatus(lockedOrder.getOrderStatus())
                    .toStatus(lockedOrder.getOrderStatus())
                    .changeSource("SEPAY_WEBHOOK")
                    .note("Nhận webhook SePay (" + gatewayTxId + ", " + paidAmountVnd
                            + "đ) nhưng đơn không thuộc luồng VietQR hợp lệ. Lưu đối soát, giữ nguyên trạng thái đơn.")
                    .build());
            notifyAllAdmins(
                    "SEPAY_INELIGIBLE_METHOD",
                    "[ĐỐI SOÁT] Chuyển khoản nhầm vào đơn không dùng QR: " + lockedOrder.getOrderCode(),
                    note + " Số tiền nhận: " + paidAmountVnd + "đ (GD: " + gatewayTxId + ").",
                    "/admin/orders"
            );
            return SepayWebhookResponse.builder()
                    .success(true)
                    .resolution("INELIGIBLE_PAYMENT_METHOD")
                    .orderCode(lockedOrder.getOrderCode())
                    .orderStatus(lockedOrder.getOrderStatus())
                    .paymentStatus(lockedOrder.getPaymentStatus())
                    .idempotentDuplicate(false)
                    .build();
        }

        long expectedVnd = lockedOrder.getTotalAmount().setScale(0, RoundingMode.HALF_UP).longValue();
        Instant now = Instant.now();

        // Quy tắc nghiêm ngặt: Chỉ tự chuyển PAID khi số tiền nhận khớp chính xác từng đồng (== tổng đơn hàng)
        if (paidAmountVnd != expectedVnd) {
            log.warn("[SEPAY_AMOUNT_MISMATCH] Đơn {} yêu cầu {}đ nhưng thực nhận {}đ (GD {}). Giữ nguyên chờ Admin đối soát.",
                    lockedOrder.getOrderCode(), expectedVnd, paidAmountVnd, gatewayTxId);

            paymentTransactionRepository.save(PaymentTransaction.builder()
                    .orderId(lockedOrder.getId())
                    .transactionCode("TX-" + lockedOrder.getOrderCode() + "-" + (System.currentTimeMillis() % 1000000))
                    .paymentProvider("SEPAY")
                    .amount(BigDecimal.valueOf(paidAmountVnd))
                    .status("FAILED")
                    .gatewayTransactionId(gatewayTxId)
                    .ipnSignatureVerified(true)
                    .rawCallbackPayload(rawJson)
                    .build());

            String diffDetail = paidAmountVnd < expectedVnd
                    ? "chuyển thiếu " + (expectedVnd - paidAmountVnd) + "đ"
                    : "chuyển dư " + (paidAmountVnd - expectedVnd) + "đ";
            String note = "Cảnh báo lệch số tiền VietQR (" + gatewayTxId + "): Đơn cần " + expectedVnd
                    + "đ nhưng nhận " + paidAmountVnd + "đ (" + diffDetail + "). Giữ nguyên chờ Admin xử lý thủ công.";

            saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                    transferAmountBd, rawContent, matchedOrderCode, lockedOrder.getId(),
                    "AMOUNT_MISMATCH_PENDING_ADMIN", note, rawJson);

            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(lockedOrder.getId())
                    .fromStatus(lockedOrder.getOrderStatus())
                    .toStatus(lockedOrder.getOrderStatus())
                    .changeSource("SEPAY_WEBHOOK")
                    .note(note)
                    .build());

            notificationService.sendUserNotification(
                    lockedOrder.getUserId(),
                    "PAYMENT_AMOUNT_MISMATCH",
                    "Giao dịch chuyển khoản đơn " + lockedOrder.getOrderCode() + " chênh lệch số tiền",
                    "Hệ thống ghi nhận khoản chuyển " + paidAmountVnd + "đ (đơn hàng cần " + expectedVnd
                            + "đ). Bộ phận Kế toán đã nhận thông báo để hỗ trợ đối soát cho bạn.",
                    "/orders"
            );

            notifyAllAdmins(
                    "SEPAY_AMOUNT_MISMATCH",
                    "[CẦN ĐỐI SOÁT] Chuyển khoản lệch số tiền đơn " + lockedOrder.getOrderCode(),
                    "Đơn " + lockedOrder.getOrderCode() + " cần " + expectedVnd + "đ nhưng nhận "
                            + paidAmountVnd + "đ (" + diffDetail + ", GD: " + gatewayTxId + ").",
                    "/admin/orders"
            );

            return SepayWebhookResponse.builder()
                    .success(true)
                    .resolution("AMOUNT_MISMATCH_PENDING_ADMIN")
                    .orderCode(lockedOrder.getOrderCode())
                    .orderStatus(lockedOrder.getOrderStatus())
                    .paymentStatus(lockedOrder.getPaymentStatus())
                    .idempotentDuplicate(false)
                    .build();
        }

        // Trường hợp đơn hàng đã được thanh toán trước đó (thu tiền mặt tại quầy trước khi webhook tới hoặc khách chuyển 2 lần)
        if ("PAID".equals(lockedOrder.getPaymentStatus())) {
            paymentTransactionRepository.save(PaymentTransaction.builder()
                    .orderId(lockedOrder.getId())
                    .transactionCode("TX-DUP-" + lockedOrder.getOrderCode() + "-" + (System.currentTimeMillis() % 1000000))
                    .paymentProvider("SEPAY")
                    .amount(BigDecimal.valueOf(paidAmountVnd))
                    .status("FAILED")
                    .gatewayTransactionId(gatewayTxId)
                    .ipnSignatureVerified(true)
                    .rawCallbackPayload(rawJson)
                    .build());

            String existingMethodNote = "CASH".equals(lockedOrder.getActualPaymentMethod())
                    ? "tiền mặt tại quầy"
                    : "giao dịch trước đó";
            String note = "Đơn " + lockedOrder.getOrderCode() + " đã PAID (" + existingMethodNote + ") nhưng nhận thêm "
                    + paidAmountVnd + "đ qua SePay (GD: " + gatewayTxId + "). Đã lưu thông tin đối soát hoàn tiền dư.";

            saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                    transferAmountBd, rawContent, matchedOrderCode, lockedOrder.getId(),
                    "ORDER_ALREADY_PAID_RECORDED_FOR_REVIEW", note, rawJson);

            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(lockedOrder.getId())
                    .fromStatus(lockedOrder.getOrderStatus())
                    .toStatus(lockedOrder.getOrderStatus())
                    .changeSource("SEPAY_WEBHOOK")
                    .note(note)
                    .build());

            notifyAllAdmins(
                    "SEPAY_OVERPAID_SECOND_TRANSFER",
                    "[CẢNH BÁO CHUYỂN TRÙNG] Đơn " + lockedOrder.getOrderCode() + " nhận thêm giao dịch chuyển khoản",
                    note,
                    "/admin/orders"
            );

            return SepayWebhookResponse.builder()
                    .success(true)
                    .resolution("ORDER_ALREADY_PAID_RECORDED_FOR_REVIEW")
                    .orderCode(lockedOrder.getOrderCode())
                    .orderStatus(lockedOrder.getOrderStatus())
                    .paymentStatus(lockedOrder.getPaymentStatus())
                    .idempotentDuplicate(false)
                    .build();
        }

        // Nhánh riêng cho Phương thức 4 đã bị hủy hoặc quá hạn giữ hàng 24h:
        // Không tự mở lại đơn, không đánh dấu PAID -> chuyển REFUND_PENDING, lưu đối soát & cảnh báo Admin
        if (isMethod4PayAtStore) {
            boolean isCancelled = "CANCELLED".equals(lockedOrder.getOrderStatus());
            boolean isExpiredHold = lockedOrder.getPickupHoldExpiresAt() != null
                    && now.isAfter(lockedOrder.getPickupHoldExpiresAt());
            boolean isClosedOrAbnormal = "COMPLETED".equals(lockedOrder.getOrderStatus())
                    || "RETURNED_RMA".equals(lockedOrder.getOrderStatus())
                    || "REFUND_PENDING".equals(lockedOrder.getPaymentStatus())
                    || "REFUNDED".equals(lockedOrder.getPaymentStatus())
                    || "PARTIALLY_REFUNDED".equals(lockedOrder.getPaymentStatus());

            if (isCancelled || isExpiredHold || isClosedOrAbnormal) {
                if (!isCancelled && isExpiredHold) {
                    orderService.cancelExpiredMethod4OrderForLatePayment(
                            lockedOrder,
                            "Đơn nhận tại cửa hàng đã quá hạn giữ hàng 24 giờ trước khi nhận tiền chuyển khoản (" + gatewayTxId + ")"
                    );
                }

                if (!"REFUNDED".equals(lockedOrder.getPaymentStatus())
                        && !"PARTIALLY_REFUNDED".equals(lockedOrder.getPaymentStatus())) {
                    lockedOrder.setPaymentStatus("REFUND_PENDING");
                    orderRepository.save(lockedOrder);
                }

                paymentTransactionRepository.save(PaymentTransaction.builder()
                        .orderId(lockedOrder.getId())
                        .transactionCode("TX-LATE-" + lockedOrder.getOrderCode() + "-" + (System.currentTimeMillis() % 1000000))
                        .paymentProvider("SEPAY")
                        .amount(BigDecimal.valueOf(paidAmountVnd))
                        .status("FAILED")
                        .gatewayTransactionId(gatewayTxId)
                        .ipnSignatureVerified(true)
                        .rawCallbackPayload(rawJson)
                        .build());

                String lateReason = "Tiền chuyển khoản đơn Nhận tại cửa hàng đến sau khi đơn đã hủy hoặc hết thời hạn giữ hàng ("
                        + gatewayTxId + ", " + expectedVnd + "đ). Không mở lại đơn, chuyển REFUND_PENDING chờ Kế toán hoàn tiền.";

                saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                        transferAmountBd, rawContent, matchedOrderCode, lockedOrder.getId(),
                        "METHOD4_LATE_OR_CANCELLED_REFUND_PENDING", lateReason, rawJson);

                orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                        .orderId(lockedOrder.getId())
                        .fromStatus(lockedOrder.getOrderStatus())
                        .toStatus(lockedOrder.getOrderStatus())
                        .changeSource("SEPAY_WEBHOOK")
                        .note(lateReason)
                        .build());

                notificationService.sendUserNotification(
                        lockedOrder.getUserId(),
                        "LATE_PAYMENT_REFUND_PENDING",
                        "Thông báo đối soát hoàn tiền đơn hàng " + lockedOrder.getOrderCode(),
                        "Giao dịch chuyển khoản " + expectedVnd + "đ đến sau khi đơn hàng đã hủy hoặc hết hạn giữ hàng. Bộ phận Kế toán sẽ liên hệ hoàn tiền cho bạn.",
                        "/orders"
                );

                notifyAllAdmins(
                        "URGENT_LATE_PAYMENT_REFUND",
                        "[CHỜ HOÀN TIỀN] Tiền chuyển khoản về muộn cho đơn " + lockedOrder.getOrderCode(),
                        lateReason,
                        "/admin/orders"
                );

                return SepayWebhookResponse.builder()
                        .success(true)
                        .resolution("METHOD4_LATE_OR_CANCELLED_REFUND_PENDING")
                        .orderCode(lockedOrder.getOrderCode())
                        .orderStatus(lockedOrder.getOrderStatus())
                        .paymentStatus(lockedOrder.getPaymentStatus())
                        .idempotentDuplicate(false)
                        .build();
            }
        }

        // Trường hợp 1: Đơn đang hoạt động bình thường (!CANCELLED)
        if (!"CANCELLED".equals(lockedOrder.getOrderStatus())) {
            if ("IN_STORE_POS".equals(lockedOrder.getOrderChannel())) {
                posService.finalizePaidPosQrOrder(lockedOrder, "SEPAY", gatewayTxId, rawJson, now);
                saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                        transferAmountBd, rawContent, matchedOrderCode, lockedOrder.getId(),
                        "POS_ORDER_COMPLETED_AND_PAID",
                        "Hoàn tất xuất bán POS tự động khi nhận chuyển khoản SePay.", rawJson);
                return SepayWebhookResponse.builder()
                        .success(true)
                        .resolution("POS_ORDER_COMPLETED_AND_PAID")
                        .orderCode(lockedOrder.getOrderCode())
                        .orderStatus(lockedOrder.getOrderStatus())
                        .paymentStatus(lockedOrder.getPaymentStatus())
                        .idempotentDuplicate(false)
                        .build();
            }

            lockedOrder.setPaymentStatus("PAID");
            lockedOrder.setActualPaymentMethod("BANK_TRANSFER");
            lockedOrder.setPaidAt(now);
            orderRepository.save(lockedOrder);

            if (Boolean.TRUE.equals(lockedOrder.getIsSplitParent())) {
                for (Order sub : orderRepository.findByParentOrderIdWithStore(lockedOrder.getId())) {
                    Order lockedSub = orderRepository.findByIdForUpdate(sub.getId()).orElseThrow();
                    if (!"CANCELLED".equals(lockedSub.getOrderStatus())) {
                        lockedSub.setPaymentStatus("PAID");
                        lockedSub.setActualPaymentMethod("BANK_TRANSFER");
                        lockedSub.setPaidAt(now);
                        orderRepository.save(lockedSub);
                    }
                }
            }

            PaymentTransaction tx = paymentTransactionRepository
                    .findTopByOrderIdOrderByCreatedAtDescIdDesc(lockedOrder.getId())
                    .filter(existing -> existing.getGatewayTransactionId() == null)
                    .orElseGet(() -> PaymentTransaction.builder()
                            .orderId(lockedOrder.getId())
                            .transactionCode("TX-" + lockedOrder.getOrderCode() + "-" + (System.currentTimeMillis() % 1000000))
                            .paymentProvider("SEPAY")
                            .amount(lockedOrder.getTotalAmount())
                            .build());
            tx.setPaymentProvider("SEPAY");
            tx.setStatus("SUCCESS");
            tx.setGatewayTransactionId(gatewayTxId);
            tx.setIpnSignatureVerified(true);
            tx.setRawCallbackPayload(rawJson);
            tx.setPaidAt(now);
            paymentTransactionRepository.save(tx);

            String paidNote = "Đã thanh toán – Chuyển khoản tự động qua SePay (Mã GD: " + gatewayTxId + ")";
            saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                    transferAmountBd, rawContent, matchedOrderCode, lockedOrder.getId(),
                    "PAID", paidNote, rawJson);

            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(lockedOrder.getId())
                    .fromStatus(lockedOrder.getOrderStatus())
                    .toStatus(lockedOrder.getOrderStatus())
                    .changeSource("SEPAY_WEBHOOK")
                    .note(paidNote)
                    .build());

            notificationService.sendUserNotification(
                    lockedOrder.getUserId(),
                    "PAYMENT_SUCCESS",
                    "Thanh toán VietQR thành công cho đơn " + lockedOrder.getOrderCode(),
                    "Hệ thống đã tự động xác nhận khoản chuyển khoản " + expectedVnd + "đ của bạn.",
                    "/orders"
            );

            return SepayWebhookResponse.builder()
                    .success(true)
                    .resolution("PAID")
                    .orderCode(lockedOrder.getOrderCode())
                    .orderStatus(lockedOrder.getOrderStatus())
                    .paymentStatus(lockedOrder.getPaymentStatus())
                    .idempotentDuplicate(false)
                    .build();
        }

        // Trường hợp 2 (chỉ dành cho Phương thức 1 VIETQR / POS đã hủy): Tiền về muộn sau 15 phút
        PaymentTransaction lateTx = paymentTransactionRepository
                .findTopByOrderIdOrderByCreatedAtDescIdDesc(lockedOrder.getId())
                .filter(existing -> existing.getGatewayTransactionId() == null)
                .orElseGet(() -> PaymentTransaction.builder()
                        .orderId(lockedOrder.getId())
                        .transactionCode("TX-" + lockedOrder.getOrderCode() + "-" + (System.currentTimeMillis() % 1000000))
                        .paymentProvider("SEPAY")
                        .amount(lockedOrder.getTotalAmount())
                        .build());
        lateTx.setPaymentProvider("SEPAY");
        lateTx.setStatus("SUCCESS");
        lateTx.setGatewayTransactionId(gatewayTxId);
        lateTx.setIpnSignatureVerified(true);
        lateTx.setRawCallbackPayload(rawJson);
        lateTx.setPaidAt(now);
        paymentTransactionRepository.save(lateTx);

        if ("IN_STORE_POS".equals(lockedOrder.getOrderChannel())) {
            lockedOrder.setPaymentStatus("REFUND_PENDING");
            lockedOrder.setPaidAt(now);
            orderRepository.save(lockedOrder);

            saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                    transferAmountBd, rawContent, matchedOrderCode, lockedOrder.getId(),
                    "POS_LATE_PAYMENT_REFUND_PENDING",
                    "Tiền VietQR về muộn sau khi phiên POS đã hủy -> Chuyển REFUND_PENDING.", rawJson);

            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(lockedOrder.getId())
                    .fromStatus("CANCELLED")
                    .toStatus("CANCELLED")
                    .changeSource("SEPAY_WEBHOOK")
                    .note("Tiền VietQR về muộn sau khi phiên POS đã hủy (" + gatewayTxId + ") -> Chuyển REFUND_PENDING chờ Kế toán hoàn tiền")
                    .build());

            notifyAllAdmins(
                    "URGENT_POS_LATE_PAYMENT_REFUND",
                    "[KHẨN CẤP] Tiền VietQR về muộn cho hóa đơn POS đã hủy: " + lockedOrder.getOrderCode(),
                    "Hóa đơn POS " + lockedOrder.getOrderCode() + " nhận tiền muộn (" + expectedVnd + "đ, GD: "
                            + gatewayTxId + ") sau khi phiên QR đã hủy. Đã chuyển REFUND_PENDING.",
                    "/admin/orders"
            );

            return SepayWebhookResponse.builder()
                    .success(true)
                    .resolution("POS_LATE_PAYMENT_REFUND_PENDING")
                    .orderCode(lockedOrder.getOrderCode())
                    .orderStatus(lockedOrder.getOrderStatus())
                    .paymentStatus(lockedOrder.getPaymentStatus())
                    .idempotentDuplicate(false)
                    .build();
        }

        boolean recovered = orderService.tryRecoverCancelledOrderOnLatePayment(
                lockedOrder, "SEPAY", gatewayTxId, now);
        String webLateResolution = recovered ? "LATE_PAYMENT_RECOVERED_AND_RESERVED" : "LATE_PAYMENT_KEPT_CANCELLED_REFUND_PENDING";
        saveWebhookEvent(gatewayTxId, sepayId, gatewayBank, accountNumber, subAccount, transferType,
                transferAmountBd, rawContent, matchedOrderCode, lockedOrder.getId(),
                webLateResolution,
                recovered ? "Tiền về muộn Phương thức 1 -> Khôi phục giữ hàng." : "Tiền về muộn Phương thức 1 -> Hết hàng, chờ hoàn tiền.",
                rawJson);

        return SepayWebhookResponse.builder()
                .success(true)
                .resolution(webLateResolution)
                .orderCode(lockedOrder.getOrderCode())
                .orderStatus(lockedOrder.getOrderStatus())
                .paymentStatus(lockedOrder.getPaymentStatus())
                .idempotentDuplicate(false)
                .build();
    }

    private boolean isMatchingReceivingAccount(String gatewayBank, String accountNumber, String subAccount) {
        String expectedAccount = normalizeAccountToken(configuredAccountNo);
        if (expectedAccount == null) {
            return false;
        }
        String normSub = normalizeAccountToken(subAccount);
        String normAcc = normalizeAccountToken(accountNumber);
        boolean accountMatches = expectedAccount.equals(normSub) || expectedAccount.equals(normAcc);
        if (!accountMatches) {
            return false;
        }
        String expectedBank = normalizeAccountToken(configuredBankId);
        String normGateway = normalizeAccountToken(gatewayBank);
        if (expectedBank != null && normGateway != null) {
            return expectedBank.equals(normGateway);
        }
        return true;
    }

    private static String normalizeAccountToken(String value) {
        if (value == null) return null;
        String cleaned = value.replaceAll("[\\s-]+", "").trim().toUpperCase(Locale.ROOT);
        return cleaned.isEmpty() ? null : cleaned;
    }

    private void saveWebhookEvent(
            String gatewayTxId,
            String sepayId,
            String gatewayBank,
            String accountNumber,
            String subAccount,
            String transferType,
            BigDecimal transferAmount,
            String transferContent,
            String extractedOrderCode,
            Long matchedOrderId,
            String resolution,
            String note,
            Map<String, Object> rawJson
    ) {
        sepayWebhookEventRepository.save(SepayWebhookEvent.builder()
                .gatewayTransactionId(gatewayTxId)
                .sepayId(sepayId)
                .gatewayBank(gatewayBank)
                .accountNumber(accountNumber)
                .subAccount(subAccount)
                .transferType(transferType)
                .transferAmount(transferAmount)
                .transferContent(transferContent)
                .extractedOrderCode(extractedOrderCode)
                .matchedOrderId(matchedOrderId)
                .resolution(resolution)
                .note(note)
                .rawPayload(rawJson)
                .build());
    }

    private void verifyAuthorizationHeader(String authHeader) {
        if (configuredApiKey == null || configuredApiKey.isBlank() || configuredApiKey.trim().startsWith("<")) {
            throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "SEPAY_WEBHOOK_NOT_CONFIGURED",
                    "Chưa cấu hình khóa xác thực SEPAY_WEBHOOK_API_KEY trên máy chủ.");
        }
        if (authHeader == null || authHeader.isBlank()) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "MISSING_SEPAY_API_KEY",
                    "Thiếu header xác thực Authorization: Apikey.");
        }
        String trimmed = authHeader.trim();
        if (trimmed.length() <= 7 || !trimmed.regionMatches(true, 0, "Apikey ", 0, 7)) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "INVALID_SEPAY_AUTH_SCHEME",
                    "Định dạng header xác thực không hợp lệ (yêu cầu 'Apikey <KEY>').");
        }
        String providedKey = trimmed.substring(7).trim();
        byte[] expectedBytes = configuredApiKey.trim().getBytes(StandardCharsets.UTF_8);
        byte[] providedBytes = providedKey.getBytes(StandardCharsets.UTF_8);

        if (!MessageDigest.isEqual(expectedBytes, providedBytes)) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "INVALID_SEPAY_API_KEY",
                    "Khóa xác thực SePay API Key không hợp lệ.");
        }
    }

    public static String extractNormalizedOrderCode(Map<String, Object> payload) {
        for (String field : List.of("content", "code", "description")) {
            String text = asString(payload.get(field));
            if (text == null || text.isBlank()) continue;
            Matcher matcher = ORDER_CODE_PATTERN.matcher(text);
            if (matcher.find()) {
                String prefix = matcher.group(1).toUpperCase(Locale.ROOT);
                String datePart = matcher.group(2);
                String seqPart = matcher.group(3);
                String splitSuffix = matcher.group(4);
                String normalized = prefix + "-" + datePart + "-" + seqPart;
                if (splitSuffix != null && !splitSuffix.isBlank()) {
                    normalized += "-S" + splitSuffix;
                }
                return normalized;
            }
        }
        return null;
    }

    private static String extractGatewayTransactionId(Map<String, Object> payload) {
        String sepayId = asString(payload.get("id"));
        if (sepayId != null && !sepayId.isBlank()) {
            return "SEPAY-" + sepayId.trim();
        }
        String refCode = asString(payload.get("referenceCode"));
        if (refCode != null && !refCode.isBlank()) {
            return "SEPAY-REF-" + refCode.trim();
        }
        throw new AppException(HttpStatus.BAD_REQUEST, "MISSING_SEPAY_TX_ID",
                "Gói tin Webhook SePay thiếu mã định danh giao dịch (id / referenceCode).");
    }

    private static BigDecimal extractTransferAmount(Map<String, Object> payload) {
        Object raw = payload.get("transferAmount");
        if (raw == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "MISSING_TRANSFER_AMOUNT",
                    "Gói tin Webhook SePay thiếu trường số tiền (transferAmount).");
        }
        try {
            return new BigDecimal(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_TRANSFER_AMOUNT",
                    "Định dạng trường transferAmount không hợp lệ.");
        }
    }

    private void notifyAllAdmins(String type, String title, String body, String deepLink) {
        for (User admin : userRepository.findByRoleInOrderByIdAsc(List.of(Role.ADMIN))) {
            notificationService.sendUserNotification(admin.getId(), type, title, body, deepLink);
        }
    }

    private static String asString(Object val) {
        return val != null ? String.valueOf(val) : null;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }
}
