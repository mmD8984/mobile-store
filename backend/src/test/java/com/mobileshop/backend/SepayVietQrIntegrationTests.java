package com.mobileshop.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.service.JwtService;
import com.mobileshop.backend.service.OrderSchedulerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Kiểm thử tích hợp toàn diện cho luồng Thanh toán VietQR Tự động qua SePay Webhook (BIDV VA):
 * - Xác thực bảo mật Authorization: Apikey.
 * - Website Checkout VIETQR (hạn 15p, ảnh qr.sepay.vn, bóc tách mã đơn xóa dấu '-', khớp chính xác từng đồng).
 * - Chặn tự động PAID khi chuyển thiếu / chuyển dư tiền (vẫn trả 200 OK cho SePay + cảnh báo Admin).
 * - Bán hàng tại quầy POS VIETQR (tạm giữ tồn + khóa IMEI RESERVED_ORDER, chặn thu ngân chuyển tay, tự động COMPLETED khi nhận Webhook).
 * - Hủy phiên chờ POS & Xử lý tiền về muộn sau 15 phút (Online khôi phục giữ hàng / POS chuyển REFUND_PENDING).
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SepayVietQrIntegrationTests {

    private static final String TEST_SEPAY_AUTH = "Apikey test-only-sepay-webhook-api-key-2026";

    @Autowired
    private WebApplicationContext context;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductSkuRepository productSkuRepository;

    @Autowired
    private ProductSerialRepository productSerialRepository;

    @Autowired
    private StoreInventoryRepository storeInventoryRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PaymentTransactionRepository paymentTransactionRepository;

    @Autowired
    private UserNotificationRepository userNotificationRepository;

    @Autowired
    private OrderSchedulerService orderSchedulerService;

    @Autowired
    private JwtService jwtService;

    @Value("${vietqr.bank-id:BIDV}")
    private String testBankId;

    @Value("${vietqr.account-no:96247TESTVA001}")
    private String testAccountNo;

    private MockMvc mockMvc;
    private String customerBearer;
    private String staffStore1Bearer;
    private User adminUser;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();

        User customer = userRepository.findByPhoneNumber("0976137402").orElseThrow();
        User staff1 = userRepository.findByPhoneNumber("0902000001").orElseThrow();
        adminUser = userRepository.findByPhoneNumber("0901000001").orElseThrow();

        customerBearer = "Bearer " + jwtService.generateToken(customer);
        staffStore1Bearer = "Bearer " + jwtService.generateToken(staff1);
    }

    @Test
    @DisplayName("SePay #1: Từ chối 401 UNAUTHORIZED khi thiếu hoặc sai khóa Authorization: Apikey")
    void sepayWebhook_rejectsMissingOrInvalidApiKey() throws Exception {
        Map<String, Object> samplePayload = Map.of(
                "id", 10001,
                "gateway", "BIDV",
                "transferType", "in",
                "transferAmount", 100000,
                "content", "ORD20261205123456"
        );

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(samplePayload)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MISSING_SEPAY_API_KEY"));

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", "Bearer wrong-scheme")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(samplePayload)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_SEPAY_AUTH_SCHEME"));

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", "Apikey wrong-secret-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(samplePayload)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_SEPAY_API_KEY"));
    }

    @Test
    @DisplayName("SePay #2: Đặt đơn Website VIETQR (hạn 15p) -> Ngân hàng xóa dấu '-' trong nội dung -> Tự động PAID chính xác")
    void storefrontVietQr_hyphenStrippedContentAndExactAmount_autoTransitionsToPaid() throws Exception {
        ProductSku accessorySku = findInStockAccessoryAtStore1();

        MvcResult checkoutRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "CLICK_AND_COLLECT",
                                "pickupStoreId", 1L,
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "paymentMethod", "VIETQR",
                                "items", List.of(jsonMap("skuId", accessorySku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"))
                .andExpect(jsonPath("$.data.paymentExpiresAt").isNotEmpty())
                .andExpect(jsonPath("$.data.paymentInfo.vietqrImageUrl", containsString("qr.sepay.vn/img")))
                .andReturn();

        JsonNode orderData = objectMapper.readTree(checkoutRes.getResponse().getContentAsString()).path("data");
        long orderId = orderData.path("id").asLong();
        String orderCode = orderData.path("orderCode").asText();
        long expectedVnd = new BigDecimal(orderData.path("totalAmount").asText())
                .setScale(0, RoundingMode.HALF_UP).longValue();

        // Giả lập nội dung chuyển khoản thực tế bị ngân hàng xóa dấu gạch ngang '-'
        String strippedCode = orderCode.replace("-", "");
        Map<String, Object> webhookPayload = jsonMap(
                "id", 880011,
                "gateway", testBankId,
                "transactionDate", "2026-12-05 02:20:00",
                "accountNumber", "8921020038",
                "subAccount", testAccountNo,
                "transferType", "in",
                "transferAmount", expectedVnd,
                "content", "MBVCB.77123." + strippedCode + ".CT TU TRAN VAN HA",
                "referenceCode", "FT263390001"
        );

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(webhookPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.resolution").value("PAID"))
                .andExpect(jsonPath("$.orderCode").value(orderCode))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.idempotentDuplicate").value(false));

        // Kiểm tra Polling API của khách hàng trả về PAID ngay lập tức
        mockMvc.perform(get("/api/v1/orders/my-orders/" + orderId)
                        .header("Authorization", customerBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.paidAt").isNotEmpty());
    }

    @Test
    @DisplayName("SePay #3: Chuyển thiếu hoặc chuyển dư 1 đồng đều KHÔNG tự chuyển PAID (trả 200 OK + lưu FAILED + báo Admin)")
    void sepayWebhook_strictExactAmountRule_blocksUnderpaidAndOverpaidWithAdminAlert() throws Exception {
        ProductSku accessorySku = findInStockAccessoryAtStore1();
        long adminUnreadBefore = userNotificationRepository.countByUserIdAndIsReadFalse(adminUser.getId());

        MvcResult checkoutRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "CLICK_AND_COLLECT",
                                "pickupStoreId", 1L,
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "paymentMethod", "VIETQR",
                                "items", List.of(jsonMap("skuId", accessorySku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode orderData = objectMapper.readTree(checkoutRes.getResponse().getContentAsString()).path("data");
        long orderId = orderData.path("id").asLong();
        String orderCode = orderData.path("orderCode").asText();
        long expectedVnd = new BigDecimal(orderData.path("totalAmount").asText())
                .setScale(0, RoundingMode.HALF_UP).longValue();

        // 1. Chuyển thiếu 1.000đ
        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 880021,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", expectedVnd - 1000L,
                                "content", orderCode
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.resolution").value("AMOUNT_MISMATCH_PENDING_ADMIN"))
                .andExpect(jsonPath("$.paymentStatus").value("UNPAID"));

        // 2. Chuyển dư 5.000đ
        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 880022,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", expectedVnd + 5000L,
                                "content", orderCode
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.resolution").value("AMOUNT_MISMATCH_PENDING_ADMIN"))
                .andExpect(jsonPath("$.paymentStatus").value("UNPAID"));

        Order unchanged = orderRepository.findById(orderId).orElseThrow();
        assertThat(unchanged.getPaymentStatus()).isEqualTo("UNPAID");
        assertThat(paymentTransactionRepository.findByGatewayTransactionId("SEPAY-880021"))
                .isPresent()
                .get()
                .extracting(PaymentTransaction::getStatus)
                .isEqualTo("FAILED");

        long adminUnreadAfter = userNotificationRepository.countByUserIdAndIsReadFalse(adminUser.getId());
        assertThat(adminUnreadAfter).isGreaterThanOrEqualTo(adminUnreadBefore + 2);
    }

    @Test
    @DisplayName("SePay #4: POS VIETQR tạm giữ tồn & IMEI, chặn thu ngân chốt tay, tự động COMPLETED & kích hoạt BH khi nhận SePay")
    void posVietQr_holdsSerialBlocksManualStaffTransitionAndAutoCompletesOnWebhook() throws Exception {
        ProductSerial inStockPhoneSerial = productSerialRepository.findAll().stream()
                .filter(ps -> "IN_STOCK".equals(ps.getStatus()) && Long.valueOf(1L).equals(ps.getCurrentStoreId()))
                .findFirst()
                .orElseThrow();
        ProductSku phoneSku = inStockPhoneSerial.getSku();
        String imei = inStockPhoneSerial.getSerialNumber();

        StoreInventory invBefore = storeInventoryRepository
                .findByStore_IdAndSku_Id(1L, phoneSku.getId()).orElseThrow();
        int qtyBefore = invBefore.getQuantity();
        int resBefore = invBefore.getReservedQuantity();

        // 1. Thu ngân tạo đơn POS chọn VIETQR -> PENDING & UNPAID, giữ chỗ reserved_quantity + IMEI RESERVED_ORDER
        MvcResult posCreateRes = mockMvc.perform(post("/api/v1/pos/orders")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "storeId", 1L,
                                "customerIdentifier", "0976137402",
                                "customerName", "Trần Văn Hà",
                                "customerPhone", "0976137402",
                                "paymentMethod", "VIETQR",
                                "items", List.of(jsonMap(
                                        "skuId", phoneSku.getId(),
                                        "quantity", 1,
                                        "imeis", List.of(imei)
                                ))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.orderChannel").value("IN_STORE_POS"))
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"))
                .andExpect(jsonPath("$.data.paymentInfo.vietqrImageUrl", containsString("qr.sepay.vn/img")))
                .andReturn();

        JsonNode posData = objectMapper.readTree(posCreateRes.getResponse().getContentAsString()).path("data");
        long posOrderId = posData.path("id").asLong();
        String posOrderCode = posData.path("orderCode").asText();
        long expectedVnd = new BigDecimal(posData.path("totalAmount").asText())
                .setScale(0, RoundingMode.HALF_UP).longValue();

        StoreInventory invDuringHold = storeInventoryRepository
                .findByStore_IdAndSku_Id(1L, phoneSku.getId()).orElseThrow();
        assertThat(invDuringHold.getQuantity()).isEqualTo(qtyBefore);
        assertThat(invDuringHold.getReservedQuantity()).isEqualTo(resBefore + 1);
        assertThat(productSerialRepository.findById(inStockPhoneSerial.getId()).orElseThrow().getStatus())
                .isEqualTo("RESERVED_ORDER");

        // 2. Chặn tuyệt đối thu ngân tự ý chuyển trạng thái thủ công khi chưa nhận Webhook
        mockMvc.perform(patch("/api/v1/orders/manage/" + posOrderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "nextStatus", "COMPLETED",
                                "note", "Thử chốt tay không qua SePay"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POS_MANUAL_TRANSITION_FORBIDDEN"));

        // 3. SePay bắn Webhook khớp chính xác tiền -> Tự động COMPLETED + PAID + trừ tồn vật lý + SOLD IMEI + ACTIVE bảo hành
        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 880031,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", expectedVnd,
                                "content", posOrderCode.replace("-", "")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("POS_ORDER_COMPLETED_AND_PAID"))
                .andExpect(jsonPath("$.orderStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        // 4. Endpoint Polling của POS trả về COMPLETED & PAID để mở phiếu in hóa đơn
        mockMvc.perform(get("/api/v1/pos/orders/" + posOrderId)
                        .header("Authorization", staffStore1Bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"));

        StoreInventory invAfterPaid = storeInventoryRepository
                .findByStore_IdAndSku_Id(1L, phoneSku.getId()).orElseThrow();
        assertThat(invAfterPaid.getQuantity()).isEqualTo(qtyBefore - 1);
        assertThat(invAfterPaid.getReservedQuantity()).isEqualTo(resBefore);

        ProductSerial soldSerial = productSerialRepository.findById(inStockPhoneSerial.getId()).orElseThrow();
        assertThat(soldSerial.getStatus()).isEqualTo("SOLD");
        assertThat(soldSerial.getWarrantyStatus()).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("SePay #5: Hủy phiên POS VIETQR trả IMEI về IN_STOCK & Xử lý Tiền về muộn sau 15 phút (Online khôi phục / POS REFUND_PENDING)")
    void cancelPosSessionAndLatePaymentHandlingShouldBeConsistent() throws Exception {
        // Phần A: Hủy phiên POS VIETQR -> trả IMEI về IN_STOCK; nếu tiền về muộn sau đó -> chuyển REFUND_PENDING an toàn
        ProductSerial serial = productSerialRepository.findAll().stream()
                .filter(ps -> "IN_STOCK".equals(ps.getStatus()) && Long.valueOf(1L).equals(ps.getCurrentStoreId()))
                .findFirst()
                .orElseThrow();

        MvcResult posCreate = mockMvc.perform(post("/api/v1/pos/orders")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "storeId", 1L,
                                "customerName", "Khách đổi ý tại quầy",
                                "customerPhone", "0911222333",
                                "paymentMethod", "VIETQR",
                                "items", List.of(jsonMap(
                                        "skuId", serial.getSku().getId(),
                                        "quantity", 1,
                                        "imeis", List.of(serial.getSerialNumber())
                                ))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode posJson = objectMapper.readTree(posCreate.getResponse().getContentAsString()).path("data");
        long posId = posJson.path("id").asLong();
        String posCode = posJson.path("orderCode").asText();
        long posVnd = new BigDecimal(posJson.path("totalAmount").asText()).setScale(0, RoundingMode.HALF_UP).longValue();

        mockMvc.perform(post("/api/v1/pos/orders/" + posId + "/cancel")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("reason", "Khách chuyển sang trả tiền mặt"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("CANCELLED"));

        assertThat(productSerialRepository.findById(serial.getId()).orElseThrow().getStatus()).isEqualTo("IN_STOCK");

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 880041,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", posVnd,
                                "content", posCode
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("POS_LATE_PAYMENT_REFUND_PENDING"))
                .andExpect(jsonPath("$.orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.paymentStatus").value("REFUND_PENDING"));

        // Phần B: Đơn Website VIETQR quá 15 phút bị Cronjob hủy -> Tiền về muộn khi kho còn hàng -> Tự khôi phục PENDING & PAID
        ProductSku accessorySku = findInStockAccessoryAtStore1();
        MvcResult webCreate = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "CLICK_AND_COLLECT",
                                "pickupStoreId", 1L,
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "paymentMethod", "VIETQR",
                                "items", List.of(jsonMap("skuId", accessorySku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode webJson = objectMapper.readTree(webCreate.getResponse().getContentAsString()).path("data");
        long webId = webJson.path("id").asLong();
        String webCode = webJson.path("orderCode").asText();
        long webVnd = new BigDecimal(webJson.path("totalAmount").asText()).setScale(0, RoundingMode.HALF_UP).longValue();

        Order webOrder = orderRepository.findById(webId).orElseThrow();
        webOrder.setPaymentExpiresAt(Instant.now().minusSeconds(120));
        orderRepository.saveAndFlush(webOrder);

        int swept = orderSchedulerService.sweepExpiredOnlinePaymentOrders();
        assertThat(swept).isGreaterThanOrEqualTo(1);
        assertThat(orderRepository.findById(webId).orElseThrow().getOrderStatus()).isEqualTo("CANCELLED");

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "id", 880042,
                                "gateway", testBankId,
                                "subAccount", testAccountNo,
                                "transferType", "in",
                                "transferAmount", webVnd,
                                "content", webCode.replace("-", "")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("LATE_PAYMENT_RECOVERED_AND_RESERVED"))
                .andExpect(jsonPath("$.orderStatus").value("PENDING"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));
    }

    private ProductSku findInStockAccessoryAtStore1() {
        return storeInventoryRepository.findAll().stream()
                .filter(inv -> inv.getStore().getId() == 1L
                        && inv.getAvailableQuantity() >= 3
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
