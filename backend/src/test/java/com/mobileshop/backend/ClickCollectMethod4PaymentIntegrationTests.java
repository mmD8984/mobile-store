package com.mobileshop.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.service.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Kiểm thử tích hợp toàn diện cho Phương thức 4: "Thanh toán khi đến nhận tại cửa hàng" (Tiền mặt hoặc SePay VietQR)
 * Bao phủ đầy đủ 7 tình huống kiểm thử bắt buộc:
 * 1. Khách mở lại đơn (cả đơn mới & đơn tạo trước bản cập nhật) từ danh sách + chi tiết đơn -> có đủ VietQR; phân biệt pickupCode vs transferContent.
 * 2. Khách, Staff và Admin mở cùng một đơn nhận QR khớp hoàn toàn; 2 đơn cùng số tiền đối chiếu chuẩn theo mã đơn.
 * 3. Khách đóng/mở lại QR rồi trả tiền mặt; Staff/Admin xác nhận thu tiền mặt -> PAID + CASH; chặn khách/nhân viên khác kho (403); chặn bàn giao máy khi còn UNPAID (409).
 * 4. Khách quét QR chuyển đúng tiền -> Webhook tự động PAID + BANK_TRANSFER kể cả khi không mở QR, giữ nguyên orderStatus (PENDING / READY_FOR_PICKUP).
 * 5. Webhook lặp lại & nhân viên bấm xác nhận tiền mặt 2 lần + chuyển khoản sau khi đã trả tiền mặt -> không ghi nhận trùng.
 * 6. Sai số tiền, sai tài khoản nhận, sai/thiếu mã đơn, đơn hủy, đơn hết hạn giữ hàng 24h -> lưu sepay_webhook_events, không mở lại đơn / không đánh dấu PAID nhầm.
 * 7. Kiểm tra hồi quy: Phương thức 1 (VIETQR), COD giao tận nơi (DELIVERY + COD) giữ nguyên hành vi; từ chối 400 đối với cổng cũ đã gỡ bỏ (VNPAY/MOMO/ZALOPAY/CARD).
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ClickCollectMethod4PaymentIntegrationTests {

    private static final String TEST_SEPAY_AUTH = "Apikey test-only-sepay-webhook-api-key-2026";

    @Autowired
    private WebApplicationContext context;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StoreInventoryRepository storeInventoryRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PaymentTransactionRepository paymentTransactionRepository;

    @Autowired
    private SepayWebhookEventRepository sepayWebhookEventRepository;

    @Autowired
    private OrderStatusHistoryRepository orderStatusHistoryRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtService jwtService;

    @Value("${vietqr.bank-id:BIDV}")
    private String testBankId;

    @Value("${vietqr.account-no:96247TESTVA001}")
    private String testAccountNo;

    private MockMvc mockMvc;
    private User customer;
    private User staffStore1;
    private User staffStore2;
    private User adminUser;
    private String customerBearer;
    private String staff1Bearer;
    private String staff2Bearer;
    private String adminBearer;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();

        customer = userRepository.findByPhoneNumber("0976137402").orElseThrow();
        staffStore1 = userRepository.findByPhoneNumber("0902000001").orElseThrow();
        staffStore2 = userRepository.findByRoleInOrderByIdAsc(List.of(Role.STAFF)).stream()
                .filter(u -> u.getStoreId() != null && !Long.valueOf(1L).equals(u.getStoreId()))
                .findFirst()
                .orElse(staffStore1);
        adminUser = userRepository.findByPhoneNumber("0901000001").orElseThrow();

        customerBearer = "Bearer " + jwtService.generateToken(customer);
        staff1Bearer = "Bearer " + jwtService.generateToken(staffStore1);
        staff2Bearer = "Bearer " + jwtService.generateToken(staffStore2);
        adminBearer = "Bearer " + jwtService.generateToken(adminUser);
    }

    @Test
    @DisplayName("TH1 & TH2: Đơn mới & đơn tạo trước cập nhật đều mở được QR khớp nhau giữa Khách/Staff/Admin; 2 đơn cùng số tiền đối chiếu theo mã đơn")
    void scenario1And2_newAndLegacyOrdersExposeIdenticalQrAndReconcileStrictlyByOrderCode() throws Exception {
        ProductSku sku = findInStockAccessoryAtStore1();

        // Tạo 2 đơn Phương thức 4 liên tiếp có cùng số tiền
        JsonNode order1 = createClickCollectMethod4Order(sku.getId());
        JsonNode order2 = createClickCollectMethod4Order(sku.getId());

        long orderId1 = order1.path("id").asLong();
        String orderCode1 = order1.path("orderCode").asText();
        String pickupCode1 = order1.path("pickupCode").asText();
        long orderId2 = order2.path("id").asLong();
        String orderCode2 = order2.path("orderCode").asText();

        assertThat(order1.path("paymentMethod").asText()).isEqualTo("COD");
        assertThat(order1.path("paymentExpiresAt").isNull()).isTrue();
        assertThat(order1.path("vietqrEligible").asBoolean()).isTrue();
        assertThat(pickupCode1).startsWith("CC-");

        // Giả lập order2 là đơn tạo TRƯỚC bản cập nhật (payment_transactions có vietqr_string = NULL, bank_account_no = NULL, transfer_content = NULL)
        PaymentTransaction legacyTx = paymentTransactionRepository.findTopByOrderIdOrderByCreatedAtDescIdDesc(orderId2).orElseThrow();
        legacyTx.setVietqrString(null);
        legacyTx.setBankAccountNo(null);
        legacyTx.setTransferContent(null);
        paymentTransactionRepository.saveAndFlush(legacyTx);

        // Kiểm tra cả danh sách lẫn chi tiết đơn của khách hàng đều trả về đủ QR & phân biệt pickupCode vs transferContent
        mockMvc.perform(get("/api/v1/orders/my-orders")
                        .header("Authorization", customerBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == " + orderId1 + ")].paymentInfo.vietqrImageUrl").isNotEmpty())
                .andExpect(jsonPath("$.data[?(@.id == " + orderId2 + ")].paymentInfo.vietqrImageUrl").isNotEmpty())
                .andExpect(jsonPath("$.data[?(@.id == " + orderId2 + ")].vietqrEligible").value(contains(true)));

        MvcResult custDetailRes = mockMvc.perform(get("/api/v1/orders/my-orders/" + orderId1)
                        .header("Authorization", customerBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentInfo.transferContent").value(orderCode1))
                .andExpect(jsonPath("$.data.pickupCode").value(pickupCode1))
                .andReturn();

        MvcResult staffDetailRes = mockMvc.perform(get("/api/v1/orders/manage/" + orderId1)
                        .header("Authorization", staff1Bearer))
                .andExpect(status().isOk())
                .andReturn();

        MvcResult adminDetailRes = mockMvc.perform(get("/api/v1/orders/manage/" + orderId1)
                        .header("Authorization", adminBearer))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode custPi = objectMapper.readTree(custDetailRes.getResponse().getContentAsString()).path("data").path("paymentInfo");
        JsonNode staffPi = objectMapper.readTree(staffDetailRes.getResponse().getContentAsString()).path("data").path("paymentInfo");
        JsonNode adminPi = objectMapper.readTree(adminDetailRes.getResponse().getContentAsString()).path("data").path("paymentInfo");

        // QR từ Khách, Nhân viên và Admin phải khớp 100% từng trường thông tin
        assertThat(staffPi.path("bankId").asText()).isEqualTo(custPi.path("bankId").asText());
        assertThat(staffPi.path("bankAccountNo").asText()).isEqualTo(custPi.path("bankAccountNo").asText());
        assertThat(staffPi.path("transferContent").asText()).isEqualTo(orderCode1);
        assertThat(staffPi.path("vietqrImageUrl").asText()).isEqualTo(custPi.path("vietqrImageUrl").asText());
        assertThat(adminPi.path("vietqrImageUrl").asText()).isEqualTo(custPi.path("vietqrImageUrl").asText());
        assertThat(custPi.path("transferContent").asText()).isNotEqualTo(pickupCode1);

        // Chuyển khoản cho đơn 2 (cùng số tiền với đơn 1) -> chỉ đơn 2 được chuyển PAID, đơn 1 giữ nguyên UNPAID!
        long amountVnd = new BigDecimal(order2.path("totalAmount").asText()).setScale(0, RoundingMode.HALF_UP).longValue();
        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 991002,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", amountVnd,
                                "content", "BIDV " + orderCode2.replace("-", "") + " chuyen tien"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("PAID"))
                .andExpect(jsonPath("$.orderCode").value(orderCode2));

        assertThat(orderRepository.findById(orderId2).orElseThrow().getPaymentStatus()).isEqualTo("PAID");
        assertThat(orderRepository.findById(orderId2).orElseThrow().getActualPaymentMethod()).isEqualTo("BANK_TRANSFER");
        assertThat(orderRepository.findById(orderId1).orElseThrow().getPaymentStatus()).isEqualTo("UNPAID");
    }

    @Test
    @DisplayName("TH3: Mở/đóng/mở lại QR không đổi đơn -> Thu tiền mặt tại quầy thành công, kiểm tra quyền server & chặn bàn giao khi chưa trả tiền")
    void scenario3_openReopenQrDoesNotMutateAndCashConfirmWorksWithStrictAuthAndHandoverGuard() throws Exception {
        ProductSku sku = findInStockAccessoryAtStore1();
        JsonNode order = createClickCollectMethod4Order(sku.getId());
        long orderId = order.path("id").asLong();
        String origExpires = order.path("pickupHoldExpiresAt").asText();

        // Mở/đóng/mở lại QR nhiều lần (GET) không làm đổi phương thức, hạn giữ hàng hay trạng thái
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/v1/orders/my-orders/" + orderId)
                            .header("Authorization", customerBearer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.paymentMethod").value("COD"))
                    .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"))
                    .andExpect(jsonPath("$.data.pickupHoldExpiresAt").value(origExpires));
        }

        // Chuyển đơn tới PREPARING -> READY_FOR_PICKUP
        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staff1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("nextStatus", "PREPARING"))))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staff1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("nextStatus", "READY_FOR_PICKUP"))))
                .andExpect(status().isOk());

        // Chặn bàn giao hoàn tất (COMPLETED) khi đơn Phương thức 4 vẫn đang UNPAID
        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staff1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("nextStatus", "COMPLETED"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_REQUIRED_BEFORE_PICKUP_HANDOVER"));

        // Khách hàng tự gọi API xác nhận thu tiền mặt -> bị chặn 403 FORBIDDEN ở tầng máy chủ
        mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/confirm-cash-payment")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        // Nhân viên khác chi nhánh bị chặn 403 STORE_SCOPE_VIOLATION (nếu có chi nhánh 2 khác chi nhánh 1)
        if (!staffStore1.getStoreId().equals(staffStore2.getStoreId())) {
            mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/confirm-cash-payment")
                            .header("Authorization", staff2Bearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("STORE_SCOPE_VIOLATION"));
        }

        // Admin bị chặn không được xác nhận chuyển khoản thủ công trên đơn Phương thức 4
        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/confirm-payment")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MANUAL_BANK_TRANSFER_FORBIDDEN_FOR_METHOD4"));

        // Nhân viên chi nhánh xác nhận thu tiền mặt tại quầy -> PAID + CASH + lưu người thu + paidAt, giữ nguyên READY_FOR_PICKUP
        mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/confirm-cash-payment")
                        .header("Authorization", staff1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("note", "Khách trả tiền mặt đủ tại quầy Q1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.alreadyPaid").value(false))
                .andExpect(jsonPath("$.data.order.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.order.actualPaymentMethod").value("CASH"))
                .andExpect(jsonPath("$.data.order.paymentConfirmedByUserId").value(staffStore1.getId()))
                .andExpect(jsonPath("$.data.order.paymentConfirmedByName").value(staffStore1.getFullName()))
                .andExpect(jsonPath("$.data.order.paidAt").isNotEmpty())
                .andExpect(jsonPath("$.data.order.orderStatus").value("READY_FOR_PICKUP"))
                .andExpect(jsonPath("$.data.order.vietqrEligible").value(false))
                .andExpect(jsonPath("$.data.order.paymentInfo.vietqrImageUrl").doesNotExist());

        // Sau khi PAID -> bàn giao máy thành công (COMPLETED)
        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staff1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("nextStatus", "COMPLETED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data.actualPaymentMethod").value("CASH"));
    }

    @Test
    @DisplayName("TH4 & TH5: Webhook tự động PAID + BANK_TRANSFER giữ nguyên orderStatus; chống lặp & không ghi trùng khi xác nhận nhiều lần")
    void scenario4And5_webhookUpdatesDecoupledPaymentAndPreventsDuplicateRecording() throws Exception {
        ProductSku sku = findInStockAccessoryAtStore1();
        JsonNode order = createClickCollectMethod4Order(sku.getId());
        long orderId = order.path("id").asLong();
        String orderCode = order.path("orderCode").asText();
        long amountVnd = new BigDecimal(order.path("totalAmount").asText()).setScale(0, RoundingMode.HALF_UP).longValue();

        // Đơn đang ở PENDING -> Webhook SePay đến ngay cả khi khách đã đóng cửa sổ QR
        Map<String, Object> webhookPayload = jsonMap(
                "id", 991004,
                "gateway", testBankId,
                "accountNumber", "8921020038",
                "subAccount", testAccountNo,
                "transferType", "in",
                "transferAmount", amountVnd,
                "content", "CHUYEN KHOAN " + orderCode
        );

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(webhookPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("PAID"))
                .andExpect(jsonPath("$.orderStatus").value("PENDING"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.idempotentDuplicate").value(false));

        // Đồng bộ trạng thái cho cả Khách và Admin/Staff (đã thanh toán Chuyển khoản, giữ nguyên PENDING)
        mockMvc.perform(get("/api/v1/orders/my-orders/" + orderId).header("Authorization", customerBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.actualPaymentMethod").value("BANK_TRANSFER"))
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING"));

        mockMvc.perform(get("/api/v1/orders/manage/" + orderId).header("Authorization", adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.actualPaymentMethod").value("BANK_TRANSFER"))
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING"));

        // Bắn lặp lại cùng webhook SePay -> Idempotent, không thêm PaymentTransaction mới
        long txCountBefore = paymentTransactionRepository.findByOrderIdOrderByCreatedAtDescIdDesc(orderId).size();
        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(webhookPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentDuplicate").value(true));

        assertThat(paymentTransactionRepository.findByOrderIdOrderByCreatedAtDescIdDesc(orderId)).hasSize((int) txCountBefore);

        // Nhân viên bấm xác nhận tiền mặt sau khi khách đã quét QR -> trả alreadyPaid = true, giữ nguyên BANK_TRANSFER, không ghi trùng
        mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/confirm-cash-payment")
                        .header("Authorization", staff1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.alreadyPaid").value(true))
                .andExpect(jsonPath("$.data.order.actualPaymentMethod").value("BANK_TRANSFER"));

        // Khách cố chuyển thêm lần thứ 2 bằng mã giao dịch ngân hàng khác -> lưu log để đối soát, giữ nguyên trạng thái đã thu
        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 991005,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", amountVnd,
                                "content", orderCode
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("ORDER_ALREADY_PAID_RECORDED_FOR_REVIEW"));

        assertThat(sepayWebhookEventRepository.findTopByGatewayTransactionIdOrderByIdDesc("SEPAY-991005")).isPresent();

        // Thử nhân viên bấm thu tiền mặt 2 lần liên tiếp trên một đơn mới -> lần 2 là no-op alreadyPaid=true
        JsonNode cashTwiceOrder = createClickCollectMethod4Order(sku.getId());
        long cashOrderId = cashTwiceOrder.path("id").asLong();
        mockMvc.perform(post("/api/v1/orders/manage/" + cashOrderId + "/confirm-cash-payment")
                        .header("Authorization", staff1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.alreadyPaid").value(false));

        mockMvc.perform(post("/api/v1/orders/manage/" + cashOrderId + "/confirm-cash-payment")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.alreadyPaid").value(true))
                .andExpect(jsonPath("$.data.order.paymentConfirmedByUserId").value(staffStore1.getId()));
    }

    @Test
    @DisplayName("TH6: Sai số tiền, sai tài khoản nhận, sai mã đơn, đơn hủy hoặc quá hạn giữ hàng 24h -> lưu đối soát, không mở lại / không PAID nhầm")
    void scenario6_invalidOrExpiredMethod4TransfersAreAuditedAndNeverMarkPaidOrReopen() throws Exception {
        ProductSku sku = findInStockAccessoryAtStore1();
        JsonNode activeOrder = createClickCollectMethod4Order(sku.getId());
        long activeId = activeOrder.path("id").asLong();
        String activeCode = activeOrder.path("orderCode").asText();
        long activeVnd = new BigDecimal(activeOrder.path("totalAmount").asText()).setScale(0, RoundingMode.HALF_UP).longValue();

        // 1. Sai tài khoản nhận (VA khác)
        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 991011,
                                "gateway", testBankId,
                                "accountNumber", "1111222233",
                                "subAccount", "WRONGVA999",
                                "transferType", "in",
                                "transferAmount", activeVnd,
                                "content", activeCode
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("ACCOUNT_MISMATCH_IGNORED"));
        assertThat(orderRepository.findById(activeId).orElseThrow().getPaymentStatus()).isEqualTo("UNPAID");
        assertThat(sepayWebhookEventRepository.findTopByGatewayTransactionIdOrderByIdDesc("SEPAY-991011")).isPresent();

        // 2. Sai số tiền (thiếu 2.000đ)
        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 991012,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", activeVnd - 2000L,
                                "content", activeCode
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("AMOUNT_MISMATCH_PENDING_ADMIN"));
        assertThat(orderRepository.findById(activeId).orElseThrow().getPaymentStatus()).isEqualTo("UNPAID");

        // 3. Không khớp mã đơn / mã đơn không tồn tại
        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 991013,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", activeVnd,
                                "content", "CHUYEN KHOAN UNG HO"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("UNMATCHED_ORDER_CODE"));
        assertThat(sepayWebhookEventRepository.findTopByGatewayTransactionIdOrderByIdDesc("SEPAY-991013")).isPresent();

        // 4. Đơn Phương thức 4 đã hủy -> không được mở QR, webhook đến không mở lại đơn & chuyển REFUND_PENDING
        mockMvc.perform(post("/api/v1/orders/my-orders/" + activeId + "/cancel")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("cancelReason", "Đổi ý không đến nhận nữa"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.data.vietqrEligible").value(false))
                .andExpect(jsonPath("$.data.paymentInfo.vietqrImageUrl").doesNotExist());

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 991014,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", activeVnd,
                                "content", activeCode
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("METHOD4_LATE_OR_CANCELLED_REFUND_PENDING"))
                .andExpect(jsonPath("$.orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.paymentStatus").value("REFUND_PENDING"));

        // 5. Đơn Phương thức 4 quá hạn giữ hàng 24h (cron chưa kịp chạy) -> không mở QR, không cho thu tiền mặt, webhook về muộn hủy giữ & chuyển REFUND_PENDING
        JsonNode expiredOrder = createClickCollectMethod4Order(sku.getId());
        long expId = expiredOrder.path("id").asLong();
        String expCode = expiredOrder.path("orderCode").asText();
        long expVnd = new BigDecimal(expiredOrder.path("totalAmount").asText()).setScale(0, RoundingMode.HALF_UP).longValue();

        Order expEntity = orderRepository.findById(expId).orElseThrow();
        expEntity.setPickupHoldExpiresAt(Instant.now().minusSeconds(300));
        orderRepository.saveAndFlush(expEntity);

        mockMvc.perform(get("/api/v1/orders/my-orders/" + expId).header("Authorization", customerBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vietqrEligible").value(false))
                .andExpect(jsonPath("$.data.paymentInfo.vietqrImageUrl").doesNotExist());

        mockMvc.perform(post("/api/v1/orders/manage/" + expId + "/confirm-cash-payment")
                        .header("Authorization", staff1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_EXPIRED_OR_CANCELLED"));

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 991015,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", expVnd,
                                "content", expCode
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("METHOD4_LATE_OR_CANCELLED_REFUND_PENDING"))
                .andExpect(jsonPath("$.orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.paymentStatus").value("REFUND_PENDING"));

        assertThat(orderStatusHistoryRepository.findByOrderIdOrderByCreatedAtAscIdAsc(expId)).isNotEmpty();
    }

    @Test
    @DisplayName("TH7: Hồi quy Phương thức 1 (VIETQR), COD giao tận nơi giữ nguyên hành vi & từ chối 400 với VNPAY/MOMO/ZALOPAY/CARD")
    void scenario7_regressionOtherMethodsAndDeliveryCodPreserveBehavior() throws Exception {
        ProductSku sku = findInStockAccessoryAtStore1();

        // 1. COD giao tận nơi (DELIVERY + COD) KHÔNG sinh mã VietQR, webhook SePay gửi nhầm mã đơn giao tận nơi không được đánh dấu PAID
        MvcResult delCodRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "DELIVERY",
                                "preferredStoreId", 1L,
                                "recipientName", "Khách COD Giao Tận Nơi",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "12 Nguyễn Huệ",
                                "latitude", 10.774596,
                                "longitude", 106.703556,
                                "paymentMethod", "COD",
                                "items", List.of(jsonMap("skuId", sku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.orderChannel").value("DELIVERY"))
                .andExpect(jsonPath("$.data.paymentMethod").value("COD"))
                .andExpect(jsonPath("$.data.vietqrEligible").value(false))
                .andExpect(jsonPath("$.data.paymentInfo.vietqrImageUrl").doesNotExist())
                .andReturn();

        JsonNode delCodData = objectMapper.readTree(delCodRes.getResponse().getContentAsString()).path("data");
        long delCodId = delCodData.path("id").asLong();
        String delCodCode = delCodData.path("orderCode").asText();
        long delCodVnd = new BigDecimal(delCodData.path("totalAmount").asText()).setScale(0, RoundingMode.HALF_UP).longValue();

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 991020,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", delCodVnd,
                                "content", delCodCode
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("INELIGIBLE_PAYMENT_METHOD"))
                .andExpect(jsonPath("$.paymentStatus").value("UNPAID"));

        // COD giao tận nơi đi PREPARING -> SHIPPING -> COMPLETED vẫn tự động chuyển PAID như trước
        for (String nextStatus : List.of("PREPARING", "SHIPPING", "COMPLETED")) {
            mockMvc.perform(patch("/api/v1/orders/manage/" + delCodId + "/status")
                            .header("Authorization", staff1Bearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(jsonMap("nextStatus", nextStatus))))
                    .andExpect(status().isOk());
        }
        assertThat(orderRepository.findById(delCodId).orElseThrow().getPaymentStatus()).isEqualTo("PAID");

        // 2. Phương thức 1 (VIETQR) sinh ảnh SePay VietQR động & hạn giữ đơn 15 phút chuẩn xác
        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "CLICK_AND_COLLECT",
                                "pickupStoreId", 1L,
                                "recipientName", "Khách VietQR Hồi Quy",
                                "recipientPhone", "0976137402",
                                "paymentMethod", "VIETQR",
                                "items", List.of(jsonMap("skuId", sku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.paymentMethod").value("VIETQR"))
                .andExpect(jsonPath("$.data.vietqrEligible").value(true))
                .andExpect(jsonPath("$.data.paymentExpiresAt").isNotEmpty())
                .andExpect(jsonPath("$.data.paymentInfo.vietqrImageUrl", containsString("qr.sepay.vn/img")))
                .andExpect(jsonPath("$.data.paymentInfo.checkoutUrl").doesNotExist());

        // 3. Từ chối 400 UNSUPPORTED_PAYMENT_METHOD đối với các cổng cũ đã loại bỏ (VNPAY, MOMO, ZALOPAY)
        for (String legacyGateway : List.of("VNPAY", "MOMO", "ZALOPAY")) {
            mockMvc.perform(post("/api/v1/orders/checkout")
                            .header("Authorization", customerBearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(jsonMap(
                                    "orderChannel", "CLICK_AND_COLLECT",
                                    "pickupStoreId", 1L,
                                    "recipientName", "Khách Thử Cổng Cũ",
                                    "recipientPhone", "0976137402",
                                    "paymentMethod", legacyGateway,
                                    "items", List.of(jsonMap("skuId", sku.getId(), "quantity", 1))
                            ))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("UNSUPPORTED_PAYMENT_METHOD"));
        }

        // 4. Từ chối 400 INVALID_POS_PAYMENT_METHOD đối với phương thức CARD tại quầy POS
        mockMvc.perform(post("/api/v1/pos/orders")
                        .header("Authorization", staff1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "storeId", 1L,
                                "customerName", "Khách POS Thử Thẻ",
                                "customerPhone", "0912345678",
                                "paymentMethod", "CARD",
                                "items", List.of(jsonMap("skuId", sku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_POS_PAYMENT_METHOD"));
    }

    private JsonNode createClickCollectMethod4Order(Long skuId) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "CLICK_AND_COLLECT",
                                "pickupStoreId", 1L,
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "paymentMethod", "COD",
                                "items", List.of(jsonMap("skuId", skuId, "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
    }

    private ProductSku findInStockAccessoryAtStore1() {
        return storeInventoryRepository.findAll().stream()
                .filter(inv -> inv.getStore().getId() == 1L
                        && inv.getAvailableQuantity() >= 8
                        && Boolean.TRUE.equals(inv.getSku().getIsActive())
                        && Boolean.FALSE.equals(inv.getSku().getProduct().getRequiresSerial()))
                .map(StoreInventory::getSku)
                .findFirst()
                .orElseThrow();
    }

    private static Map<String, Object> jsonMap(Object... kvs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kvs.length; i += 2) {
            m.put(String.valueOf(kvs[i]), kvs[i + 1]);
        }
        return m;
    }
}
