package com.mobileshop.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.service.JwtService;
import com.mobileshop.backend.service.OrderSchedulerService;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Bộ kiểm thử tích hợp toàn diện Giai đoạn 2 (13 chức năng) & Giai đoạn 3 (9 chức năng) + SQL Catalog (Mục 2.4).
 * Chạy trên PostgreSQL 17 (mobile_store_db) với @Transactional tự động rollback cuối mỗi test,
 * bảo toàn nguyên vẹn 100 sản phẩm, 212 SKU và 703 ảnh thực tế.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class Phase2AndPhase3ComprehensiveTests {

    @Autowired
    private WebApplicationContext context;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductSkuRepository productSkuRepository;

    @Autowired
    private ProductSerialRepository productSerialRepository;

    @Autowired
    private StoreRepository storeRepository;

    @Autowired
    private StoreInventoryRepository storeInventoryRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @Autowired
    private VoucherRepository voucherRepository;

    @Autowired
    private FlashSaleCampaignRepository flashSaleCampaignRepository;

    @Autowired
    private FlashSaleItemRepository flashSaleItemRepository;

    private static final String TEST_SEPAY_AUTH = "Apikey test-only-sepay-webhook-api-key-2026";

    @Autowired
    private CrossSellComboRepository crossSellComboRepository;

    @Autowired
    private OrderSchedulerService orderSchedulerService;

    @Autowired
    private JwtService jwtService;

    @Value("${vietqr.bank-id:BIDV}")
    private String testBankId;

    @Value("${vietqr.account-no:96247TESTVA001}")
    private String testAccountNo;

    private MockMvc mockMvc;

    private User customerUser;
    private User staffStore1;
    private User staffStore2;
    private User adminUser;

    private String customerBearer;
    private String staffStore1Bearer;
    private String staffStore2Bearer;
    private String adminBearer;

    private static Map<String, Object> jsonMap(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();

        customerUser = userRepository.findByPhoneNumber("0976137402").orElseThrow();
        staffStore1 = userRepository.findByPhoneNumber("0902000001").orElseThrow();
        staffStore2 = userRepository.findAll().stream()
                .filter(u -> u.getRole() == Role.STAFF && u.getStoreId() != null && u.getStoreId() == 2L)
                .findFirst()
                .orElseGet(() -> userRepository.save(User.builder()
                        .fullName("Nhân viên Chi nhánh 2 Test")
                        .phoneNumber("0902999882")
                        .isPhoneVerified(true)
                        .role(Role.STAFF)
                        .storeId(2L)
                        .status(UserStatus.ACTIVE)
                        .build()));
        adminUser = userRepository.findByPhoneNumber("0901000001").orElseThrow();

        customerBearer = "Bearer " + jwtService.generateToken(customerUser);
        staffStore1Bearer = "Bearer " + jwtService.generateToken(staffStore1);
        staffStore2Bearer = "Bearer " + jwtService.generateToken(staffStore2);
        adminBearer = "Bearer " + jwtService.generateToken(adminUser);
    }

    // =========================================================================
    // 1. MỤC 2.4, CN 21 & CN 22: SQL PAGED CATALOG + JSONB SPEC FILTER + DEVICE COMPATIBILITY
    // =========================================================================

    @Test
    @DisplayName("Mục 2.4 & CN 21: Phân trang SQL + Bộ lọc thông số kỹ thuật động JSONB (@>) chính xác")
    void sqlPagedCatalogAndDynamicJsonbSpecFilter() throws Exception {
        MvcResult res = mockMvc.perform(get("/api/v1/products/paged")
                        .param("productType", "PHONE")
                        .param("sortBy", "PRICE_ASC")
                        .param("page", "1")
                        .param("size", "8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(lessThanOrEqualTo(8)))
                .andExpect(jsonPath("$.data.totalElements").value(greaterThan(20)))
                .andReturn();

        JsonNode page1 = objectMapper.readTree(res.getResponse().getContentAsString()).get("data");
        int totalPhones = page1.get("totalElements").asInt();

        // Lọc thông số kỹ thuật JSONB (ví dụ RAM = 12GB) phải nhỏ hơn tổng điện thoại và khớp thông số
        MvcResult filteredRes = mockMvc.perform(get("/api/v1/products/paged")
                        .param("productType", "PHONE")
                        .param("spec_ram", "12GB")
                        .param("page", "1")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode filtered = objectMapper.readTree(filteredRes.getResponse().getContentAsString()).get("data");
        int ram12Count = filtered.get("totalElements").asInt();
        assertThat(ram12Count).isGreaterThan(0).isLessThan(totalPhones);
    }

    @Test
    @DisplayName("CN 22: Lọc phụ kiện theo dòng máy điện thoại tương thích (deviceModelSlug)")
    void cn22_accessoryCompatibilityFilterByDeviceModel() throws Exception {
        mockMvc.perform(get("/api/v1/device-models"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(greaterThanOrEqualTo(5)));

        MvcResult res = mockMvc.perform(get("/api/v1/products/paged")
                        .param("deviceModelSlug", "iphone-16-pro-max")
                        .param("page", "1")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode data = objectMapper.readTree(res.getResponse().getContentAsString()).get("data");
        assertThat(data.get("totalElements").asInt()).isGreaterThan(0);
        for (JsonNode item : data.get("items")) {
            assertThat(item.get("productType").asText()).isNotEqualTo("PHONE");
        }
    }

    // =========================================================================
    // 2. CN 23: CROSS-SELL COMBO CONDITIONAL DISCOUNT IN CART & CHECKOUT
    // =========================================================================

    @Test
    @DisplayName("CN 23: Mua kèm phụ kiện trợ giá tự động giảm khi chọn máy chính và hủy giảm khi bỏ chọn máy chính")
    void cn23_crossSellComboConditionalPricingInCart() throws Exception {
        mockMvc.perform(delete("/api/v1/cart").header("Authorization", customerBearer))
                .andExpect(status().isOk());

        CrossSellCombo combo = crossSellComboRepository.findAll().stream()
                .filter(c -> Boolean.TRUE.equals(c.getIsActive()))
                .findFirst()
                .orElseThrow();

        Product mainProduct = productRepository.findById(combo.getMainProductId()).orElseThrow();
        ProductSku mainSku = productSkuRepository.findByProductIdOrderBySalePriceAscIdAsc(mainProduct.getId()).stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst()
                .orElseThrow();
        ProductSku companionSku = productSkuRepository.findById(combo.getCompanionSku().getId()).orElseThrow();

        // Thêm trọn bộ máy chính + phụ kiện mua kèm
        MvcResult addRes = mockMvc.perform(post("/api/v1/cart/items/combo")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "mainSkuId", mainSku.getId(),
                                "mainQuantity", 1,
                                "comboIds", List.of(combo.getId())
                        ))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode cartWithMain = objectMapper.readTree(addRes.getResponse().getContentAsString()).get("data");
        JsonNode compRow = null;
        for (JsonNode it : cartWithMain.get("items")) {
            if (it.get("skuId").asLong() == companionSku.getId()) {
                compRow = it;
            }
        }
        assertThat(compRow).isNotNull();
        assertThat(compRow.get("isComboDiscountApplied").asBoolean()).isTrue();
        BigDecimal discountedPrice = new BigDecimal(compRow.get("unitPrice").asText());
        assertThat(discountedPrice).isLessThan(companionSku.getSalePrice());

        // Bỏ chọn máy chính -> phụ kiện tự động quay về giá bán lẻ gốc!
        MvcResult unselectRes = mockMvc.perform(patch("/api/v1/cart/items/" + mainSku.getId() + "/select")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("selected", false))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode cartWithoutMain = objectMapper.readTree(unselectRes.getResponse().getContentAsString()).get("data");
        for (JsonNode it : cartWithoutMain.get("items")) {
            if (it.get("skuId").asLong() == companionSku.getId()) {
                assertThat(it.get("isComboDiscountApplied").asBoolean()).isFalse();
                assertThat(new BigDecimal(it.get("unitPrice").asText()))
                        .isEqualByComparingTo(companionSku.getSalePrice());
            }
        }
    }

    // =========================================================================
    // 3. CN 24: AUTOMATIC MULTI-WAREHOUSE SPLIT ORDER (PARENT + SUB-ORDERS)
    // =========================================================================

    @Test
    @DisplayName("CN 24: Tự động tách đơn đa kho (Parent Order + Sub-orders) và hủy độc lập kiện con")
    void cn24_automaticSplitOrderParentAndSubOrders() throws Exception {
        Store store1 = storeRepository.findById(1L).orElseThrow();
        Store store2 = storeRepository.findById(2L).orElseThrow();
        Product accProduct = productRepository.findAll().stream()
                .filter(p -> "ACCESSORY".equals(p.getProductType()) && Boolean.TRUE.equals(p.getIsActive()))
                .findFirst().orElseThrow();

        ProductSku skuOnlyStore1 = productSkuRepository.save(ProductSku.builder()
                .product(accProduct)
                .skuCode("SPLIT-S1-" + System.nanoTime())
                .name("Phụ kiện độc quyền Kho 1")
                .listPrice(new BigDecimal("500000"))
                .salePrice(new BigDecimal("400000"))
                .weightGrams(200)
                .isActive(true)
                .build());

        ProductSku skuOnlyStore2 = productSkuRepository.save(ProductSku.builder()
                .product(accProduct)
                .skuCode("SPLIT-S2-" + System.nanoTime())
                .name("Phụ kiện độc quyền Kho 2")
                .listPrice(new BigDecimal("600000"))
                .salePrice(new BigDecimal("500000"))
                .weightGrams(200)
                .isActive(true)
                .build());

        storeInventoryRepository.save(StoreInventory.builder()
                .store(store1).sku(skuOnlyStore1).quantity(5).reservedQuantity(0).transferHoldQuantity(0).build());
        storeInventoryRepository.save(StoreInventory.builder()
                .store(store2).sku(skuOnlyStore2).quantity(5).reservedQuantity(0).transferHoldQuantity(0).build());

        // Chưa bật allowSplitOrder -> từ chối 409 yêu cầu xác nhận tách kiện
        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "DELIVERY",
                                "recipientName", "Nguyễn Văn Tách Đơn",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "12 Nguyễn Huệ",
                                "latitude", 10.7769,
                                "longitude", 106.7009,
                                "allowSplitOrder", false,
                                "paymentMethod", "COD",
                                "items", List.of(
                                        jsonMap("skuId", skuOnlyStore1.getId(), "quantity", 1),
                                        jsonMap("skuId", skuOnlyStore2.getId(), "quantity", 1)
                                )
                        ))))
                .andExpect(status().isConflict());

        // Bật allowSplitOrder = true -> tạo Parent Order + 2 Sub-orders tại Kho 1 và Kho 2
        MvcResult okRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "DELIVERY",
                                "recipientName", "Nguyễn Văn Tách Đơn",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "12 Nguyễn Huệ",
                                "latitude", 10.7769,
                                "longitude", 106.7009,
                                "allowSplitOrder", true,
                                "paymentMethod", "COD",
                                "items", List.of(
                                        jsonMap("skuId", skuOnlyStore1.getId(), "quantity", 1),
                                        jsonMap("skuId", skuOnlyStore2.getId(), "quantity", 1)
                                )
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.isSplitParent").value(true))
                .andExpect(jsonPath("$.data.subOrders.length()").value(2))
                .andReturn();

        JsonNode parentJson = objectMapper.readTree(okRes.getResponse().getContentAsString()).get("data");
        long sub1Id = parentJson.get("subOrders").get(0).get("id").asLong();

        // Hủy riêng Kiện con 1 -> giải phóng tồn kho của kiện con 1, kiện con 2 vẫn giữ hàng bình thường
        mockMvc.perform(post("/api/v1/orders/my-orders/" + sub1Id + "/cancel")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("cancelReason", "Đổi ý hủy bớt 1 kiện con"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("CANCELLED"));
    }

    // =========================================================================
    // 4. CN 25, CN 29 & CN 30: CLICK & COLLECT 24H + CRONJOB TIMEOUT
    // =========================================================================

    @Test
    @DisplayName("CN 25, CN 29 & CN 30: Đặt giữ nhận tại cửa hàng 24h, thông báo sẵn sàng và Cronjob tự hủy quá 24h")
    void cn25_cn29_cn30_clickAndCollectLifecycleAndTimeoutSweep() throws Exception {
        Store store1 = storeRepository.findById(1L).orElseThrow();
        Product accProduct = productRepository.findAll().stream()
                .filter(p -> "ACCESSORY".equals(p.getProductType()) && Boolean.TRUE.equals(p.getIsActive()))
                .findFirst().orElseThrow();
        ProductSku testSku = productSkuRepository.save(ProductSku.builder()
                .product(accProduct)
                .skuCode("CNC-24H-" + System.nanoTime())
                .name("Sạc nhanh C&C Test")
                .listPrice(new BigDecimal("800000"))
                .salePrice(new BigDecimal("690000"))
                .weightGrams(150)
                .isActive(true)
                .build());
        storeInventoryRepository.save(StoreInventory.builder()
                .store(store1).sku(testSku).quantity(4).reservedQuantity(0).transferHoldQuantity(0).build());

        MvcResult createRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "CLICK_AND_COLLECT",
                                "pickupStoreId", 1L,
                                "recipientName", "Trần Nhận Tại Shop",
                                "recipientPhone", "0976137402",
                                "paymentMethod", "COD",
                                "items", List.of(jsonMap("skuId", testSku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.orderChannel").value("CLICK_AND_COLLECT"))
                .andExpect(jsonPath("$.data.shippingFee").value(0))
                .andExpect(jsonPath("$.data.pickupCode").isNotEmpty())
                .andReturn();

        long orderId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .get("data").get("id").asLong();

        // Nhân viên chuyển PREPARING -> READY_FOR_PICKUP -> sinh thông báo cho khách hàng
        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("nextStatus", "PREPARING", "note", "Chuẩn bị máy"))))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("nextStatus", "READY_FOR_PICKUP", "note", "Sẵn sàng tại quầy"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("READY_FOR_PICKUP"));

        mockMvc.perform(get("/api/v1/notifications").header("Authorization", customerBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unreadCount").value(greaterThanOrEqualTo(1)));

        // Giả lập đơn quá hạn 24 giờ -> Cronjob quét tự động hủy đơn & nhả reserved_quantity về 0
        Order entity = orderRepository.findById(orderId).orElseThrow();
        entity.setPickupHoldExpiresAt(Instant.now().minusSeconds(60));
        orderRepository.saveAndFlush(entity);

        int swept = orderSchedulerService.sweepExpiredClickAndCollectOrders();
        assertThat(swept).isGreaterThanOrEqualTo(1);

        Order afterSweep = orderRepository.findById(orderId).orElseThrow();
        assertThat(afterSweep.getOrderStatus()).isEqualTo("CANCELLED");

        StoreInventory invAfter = storeInventoryRepository.findByStore_IdAndSku_Id(1L, testSku.getId()).orElseThrow();
        assertThat(invAfter.getReservedQuantity()).isZero();
        assertThat(invAfter.getAvailableQuantity()).isEqualTo(4);
    }

    // =========================================================================
    // 5. CN 26 & CN 30: SEPAY VIETQR 15M, WEBHOOK IDEMPOTENCY & LATE PAYMENT BRANCH A / B
    // =========================================================================

    @Test
    @DisplayName("CN 26 & CN 30: SePay VietQR Idempotency + Tiền về muộn sau 15 phút (Nhánh A khôi phục & Nhánh B chờ hoàn tiền) + Chặn endpoint cổng cũ")
    void cn26_cn30_onlinePaymentIpnIdempotencyAndLatePaymentBranches() throws Exception {
        Store store1 = storeRepository.findById(1L).orElseThrow();
        Product accProduct = productRepository.findAll().stream()
                .filter(p -> "ACCESSORY".equals(p.getProductType()) && Boolean.TRUE.equals(p.getIsActive()))
                .findFirst().orElseThrow();

        ProductSku paySku = productSkuRepository.save(ProductSku.builder()
                .product(accProduct)
                .skuCode("PAY-15M-" + System.nanoTime())
                .name("Tai nghe VietQR Pay Test")
                .listPrice(new BigDecimal("1200000"))
                .salePrice(new BigDecimal("1000000"))
                .weightGrams(180)
                .isActive(true)
                .build());
        StoreInventory inv = storeInventoryRepository.save(StoreInventory.builder()
                .store(store1).sku(paySku).quantity(2).reservedQuantity(0).transferHoldQuantity(0).build());

        // Tạo đơn VIETQR #1 -> Cronjob quét hết hạn 15 phút -> Tiền về muộn khi KHO VẪN CÒN HÀNG (Nhánh A: Khôi phục đơn!)
        MvcResult ord1Res = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "CLICK_AND_COLLECT",
                                "pickupStoreId", 1L,
                                "recipientName", "Khách VietQR Nhánh A",
                                "recipientPhone", "0976137402",
                                "paymentMethod", "VIETQR",
                                "items", List.of(jsonMap("skuId", paySku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode ord1Data = objectMapper.readTree(ord1Res.getResponse().getContentAsString()).get("data");
        long ord1Id = ord1Data.get("id").asLong();
        String ord1Code = ord1Data.get("orderCode").asText();
        long ord1Amount = ord1Data.get("totalAmount").asLong();

        // Đảm bảo các endpoint cổng cũ đã gỡ bỏ (/sandbox/complete, /ipn/VNPAY, /orders/{id}/create-url) không thể thực thi thanh toán
        mockMvc.perform(post("/api/v1/payments/sandbox/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderCode", ord1Code,
                                "provider", "VNPAY",
                                "signature", "legacy-removed"
                        ))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/payments/ipn/VNPAY")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderCode", ord1Code,
                                "amount", ord1Amount,
                                "gatewayTransactionId", "LEGACY-IPN-REMOVED",
                                "responseCode", "00"
                        ))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/payments/orders/" + ord1Id + "/create-url")
                        .header("Authorization", customerBearer))
                .andExpect(status().isNotFound());

        assertThat(orderRepository.findById(ord1Id).orElseThrow().getPaymentStatus()).isEqualTo("UNPAID");

        Order ord1Entity = orderRepository.findById(ord1Id).orElseThrow();
        ord1Entity.setPaymentExpiresAt(Instant.now().minusSeconds(120));
        orderRepository.saveAndFlush(ord1Entity);

        assertThat(orderSchedulerService.sweepExpiredOnlinePaymentOrders()).isGreaterThanOrEqualTo(1);
        assertThat(orderRepository.findById(ord1Id).orElseThrow().getOrderStatus()).isEqualTo("CANCELLED");

        // Bắn SePay Webhook hợp lệ đến muộn -> Nhánh A tự động giữ lại tồn kho và khôi phục đơn sang PENDING + PAID (BANK_TRANSFER)!
        long lateSepayIdA = System.nanoTime() % 1_000_000_000L;
        Map<String, Object> lateSepayA = jsonMap(
                "id", lateSepayIdA,
                "gateway", testBankId,
                "subAccount", testAccountNo,
                "transferType", "in",
                "transferAmount", ord1Amount,
                "content", "BIDV " + ord1Code.replace("-", "") + " thanh toan muon A",
                "referenceCode", "FT-LATE-A-" + lateSepayIdA
        );

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(lateSepayA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("LATE_PAYMENT_RECOVERED_AND_RESERVED"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.orderStatus").value("PENDING"));

        assertThat(orderRepository.findById(ord1Id).orElseThrow().getActualPaymentMethod()).isEqualTo("BANK_TRANSFER");

        // Bắn lặp lại chính gói tin SePay Webhook đó lần 2 -> Idempotent (idempotentDuplicate = true)
        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(lateSepayA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentDuplicate").value(true));

        // Tạo đơn VIETQR #2 cho chiếc cuối cùng -> hết hạn 15 phút -> khách khác mua hết sạch kho -> Tiền về muộn (Nhánh B: REFUND_PENDING!)
        MvcResult ord2Res = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "CLICK_AND_COLLECT",
                                "pickupStoreId", 1L,
                                "recipientName", "Khách VietQR Nhánh B",
                                "recipientPhone", "0976137402",
                                "paymentMethod", "VIETQR",
                                "items", List.of(jsonMap("skuId", paySku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode ord2Data = objectMapper.readTree(ord2Res.getResponse().getContentAsString()).get("data");
        long ord2Id = ord2Data.get("id").asLong();
        String ord2Code = ord2Data.get("orderCode").asText();
        long ord2Amount = ord2Data.get("totalAmount").asLong();

        Order ord2Entity = orderRepository.findById(ord2Id).orElseThrow();
        ord2Entity.setPaymentExpiresAt(Instant.now().minusSeconds(120));
        orderRepository.saveAndFlush(ord2Entity);
        orderSchedulerService.sweepExpiredOnlinePaymentOrders();

        // Làm cạn chiếc cuối cùng trong kho (quantity = 1 đang bị giữ bởi ord1)
        StoreInventory freshInv = storeInventoryRepository.findById(inv.getId()).orElseThrow();
        freshInv.setQuantity(freshInv.getReservedQuantity());
        storeInventoryRepository.saveAndFlush(freshInv);

        long lateSepayIdB = (System.nanoTime() + 7) % 1_000_000_000L;
        Map<String, Object> lateSepayB = jsonMap(
                "id", lateSepayIdB,
                "gateway", testBankId,
                "subAccount", testAccountNo,
                "transferType", "in",
                "transferAmount", ord2Amount,
                "content", "BIDV " + ord2Code.replace("-", "") + " thanh toan muon B",
                "referenceCode", "FT-LATE-B-" + lateSepayIdB
        );

        mockMvc.perform(post("/api/v1/payments/webhook/sepay")
                        .header("Authorization", TEST_SEPAY_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(lateSepayB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("LATE_PAYMENT_KEPT_CANCELLED_REFUND_PENDING"))
                .andExpect(jsonPath("$.orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.paymentStatus").value("REFUND_PENDING"));
    }

    // =========================================================================
    // 6. CN 38: INTER-BRANCH STOCK TRANSFER WITH 100% N IMEI SCAN OUT & IN
    // =========================================================================

    @Test
    @DisplayName("CN 38: Điều chuyển kho liên chi nhánh (PENDING -> TRANSFER_HOLD -> IN_TRANSIT -> COMPLETED)")
    void cn38_interBranchStockTransferWithImeiVerification() throws Exception {
        Store store1 = storeRepository.findById(1L).orElseThrow();
        Store store2 = storeRepository.findById(2L).orElseThrow();
        Product phoneProduct = productRepository.findAll().stream()
                .filter(p -> "PHONE".equals(p.getProductType()) && Boolean.TRUE.equals(p.getRequiresSerial()))
                .findFirst().orElseThrow();

        ProductSku trSku = productSkuRepository.save(ProductSku.builder()
                .product(phoneProduct)
                .skuCode("TRF-PH-" + System.nanoTime())
                .name("Điện thoại Điều chuyển Test")
                .listPrice(new BigDecimal("15000000"))
                .salePrice(new BigDecimal("13990000"))
                .weightGrams(220)
                .isActive(true)
                .build());

        storeInventoryRepository.save(StoreInventory.builder()
                .store(store1).sku(trSku).quantity(2).reservedQuantity(0).transferHoldQuantity(0).build());

        String imei1 = String.format("3599880%08d", System.nanoTime() % 100_000_000L);
        String imei2 = String.format("3599881%08d", System.nanoTime() % 100_000_000L);
        productSerialRepository.save(ProductSerial.builder()
                .sku(trSku).currentStoreId(1L).serialNumber(imei1).status("IN_STOCK").build());
        productSerialRepository.save(ProductSerial.builder()
                .sku(trSku).currentStoreId(1L).serialNumber(imei2).status("IN_STOCK").build());

        // 1. Tạo lệnh điều chuyển 2 máy từ Kho 1 -> Kho 2
        MvcResult createRes = mockMvc.perform(post("/api/v1/transfers")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "fromStoreId", 1L,
                                "toStoreId", 2L,
                                "note", "Điều chuyển bổ sung hàng cuối tuần",
                                "items", List.of(jsonMap("skuId", trSku.getId(), "quantity", 2))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();

        JsonNode trJson = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("data");
        long transferId = trJson.get("id").asLong();
        long itemId = trJson.get("items").get(0).get("id").asLong();

        // 2. Kho 1 khóa giữ hàng TRANSFER_HOLD
        mockMvc.perform(post("/api/v1/transfers/" + transferId + "/hold")
                        .header("Authorization", staffStore1Bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TRANSFER_HOLD"));

        StoreInventory invHold = storeInventoryRepository.findByStore_IdAndSku_Id(1L, trSku.getId()).orElseThrow();
        assertThat(invHold.getReservedQuantity()).isEqualTo(2);
        assertThat(invHold.getTransferHoldQuantity()).isEqualTo(2);
        assertThat(invHold.getAvailableQuantity()).isZero();

        // 3. Quét mới 1/2 IMEI mà cố bấm Dispatch -> chặn!
        mockMvc.perform(post("/api/v1/transfers/" + transferId + "/items/" + itemId + "/scan-out")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("serialNumber", imei1))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/transfers/" + transferId + "/dispatch")
                        .header("Authorization", staffStore1Bearer))
                .andExpect(status().isBadRequest());

        // Quét đủ chiếc thứ 2 -> Dispatch sang IN_TRANSIT thành công
        mockMvc.perform(post("/api/v1/transfers/" + transferId + "/items/" + itemId + "/scan-out")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("serialNumber", imei2))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/transfers/" + transferId + "/dispatch")
                        .header("Authorization", staffStore1Bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_TRANSIT"));

        // 4. Kho 2 quét đối soát đủ 100% 2 mã IMEI -> COMPLETED!
        mockMvc.perform(post("/api/v1/transfers/" + transferId + "/receive")
                        .header("Authorization", staffStore2Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "scannedImeis", List.of(imei1, imei2),
                                "note", "Kho 2 đã nhận đủ 2 máy"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        StoreInventory destInv = storeInventoryRepository.findByStore_IdAndSku_Id(2L, trSku.getId()).orElseThrow();
        assertThat(destInv.getQuantity()).isEqualTo(2);
        assertThat(destInv.getAvailableQuantity()).isEqualTo(2);
        assertThat(productSerialRepository.findBySerialNumberWithSkuAndProduct(imei1).orElseThrow().getCurrentStoreId()).isEqualTo(2L);

        // Kiểm tra biên bản in HTML
        mockMvc.perform(get("/api/v1/transfers/" + transferId + "/print")
                        .header("Authorization", staffStore2Bearer))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(imei1)));
    }

    // =========================================================================
    // 7. CN 40, CN 42, CN 43: VOUCHER, FLASH SALE, VAT E-INVOICE & LOYALTY OTP >= 50
    // =========================================================================

    @Test
    @DisplayName("CN 40, CN 42 & CN 43: Voucher + Tiêu >= 50 điểm bắt buộc OTP + Xuất Hóa đơn VAT tự động khi hoàn tất")
    void cn40_cn42_cn43_voucherLoyaltyOtpAndVatAutoIssue() throws Exception {
        // Cấp cho khách 120 điểm thưởng ở hạng mặc định MEMBER (annualSpend = 0, tierId = 1, 0%) để test chuẩn xác ngưỡng >= 50 điểm bắt buộc OTP
        customerUser.setAnnualSpend(BigDecimal.ZERO);
        customerUser.setLoyaltyTierId((short) 1);
        customerUser.setLoyaltyPoints(120);
        userRepository.saveAndFlush(customerUser);

        Store store1 = storeRepository.findById(1L).orElseThrow();
        Product accProduct = productRepository.findAll().stream()
                .filter(p -> "ACCESSORY".equals(p.getProductType()) && Boolean.TRUE.equals(p.getIsActive()))
                .findFirst().orElseThrow();
        ProductSku sku = productSkuRepository.save(ProductSku.builder()
                .product(accProduct)
                .skuCode("VIP-VAT-" + System.nanoTime())
                .name("Trạm sạc Doanh nghiệp Test")
                .listPrice(new BigDecimal("3500000"))
                .salePrice(new BigDecimal("3000000"))
                .weightGrams(400)
                .isActive(true)
                .build());
        storeInventoryRepository.save(StoreInventory.builder()
                .store(store1).sku(sku).quantity(5).reservedQuantity(0).transferHoldQuantity(0).build());

        Voucher voucher = voucherRepository.save(Voucher.builder()
                .code("TESTVIP200K")
                .name("Ưu đãi kiểm thử 200K")
                .discountType("FIXED_AMOUNT")
                .discountValue(new BigDecimal("200000"))
                .minOrderAmount(new BigDecimal("1000000"))
                .totalQuota(10)
                .usedCount(0)
                .usageLimitPerUser((short) 2)
                .startAt(Instant.now().minusSeconds(3600))
                .endAt(Instant.now().plusSeconds(86400))
                .isActive(true)
                .build());

        // Tra cứu MST doanh nghiệp
        mockMvc.perform(get("/api/v1/vat/lookup-tax-code/0100109106"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.companyName").isNotEmpty());

        // Cố tiêu 60 điểm (>= 50) mà KHÔNG truyền mã OTP -> bị chặn 400!
        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "CLICK_AND_COLLECT",
                                "pickupStoreId", 1L,
                                "recipientName", "Khách Doanh Nghiệp VIP",
                                "recipientPhone", "0976137402",
                                "paymentMethod", "COD",
                                "voucherCode", voucher.getCode(),
                                "loyaltyPointsToRedeem", 60,
                                "items", List.of(jsonMap("skuId", sku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isBadRequest());

        // Gửi yêu cầu nhận mã OTP tiêu 60 điểm (nhận devOtpCode trong test profile)
        MvcResult otpRes = mockMvc.perform(post("/api/v1/loyalty/send-redeem-otp")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("pointsToRedeem", 60))))
                .andExpect(status().isOk())
                .andReturn();

        String otpCode = objectMapper.readTree(otpRes.getResponse().getContentAsString())
                .get("data").get("devOtpCode").asText();

        // Đặt đơn kèm Voucher (giảm 200k) + 60 điểm OTP (giảm 60k) + Yêu cầu Hóa đơn VAT
        MvcResult checkoutRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "CLICK_AND_COLLECT",
                                "pickupStoreId", 1L,
                                "recipientName", "Khách Doanh Nghiệp VIP",
                                "recipientPhone", "0976137402",
                                "paymentMethod", "COD",
                                "voucherCode", voucher.getCode(),
                                "loyaltyPointsToRedeem", 60,
                                "loyaltyOtpCode", otpCode,
                                "requiresVatInvoice", true,
                                "vatInvoiceInfo", jsonMap(
                                        "buyerTaxCode", "0100109106",
                                        "buyerCompanyName", "TẬP ĐOÀN CÔNG NGHIỆP - VIỄN THÔNG QUÂN ĐỘI",
                                        "buyerAddress", "Lô D26 Khu đô thị mới Cầu Giấy, Hà Nội",
                                        "receiverEmail", "ketoan@viettel-test.vn"
                                ),
                                "items", List.of(jsonMap("skuId", sku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.voucherDiscountAmount").value(200000))
                .andExpect(jsonPath("$.data.loyaltyDiscountAmount").value(60000))
                .andExpect(jsonPath("$.data.totalAmount").value(2740000))
                .andReturn();

        long orderId = objectMapper.readTree(checkoutRes.getResponse().getContentAsString())
                .get("data").get("id").asLong();

        // Thu tiền mặt tại quầy trước khi bàn giao máy hoàn tất cho đơn Nhận tại cửa hàng (Quyết định Phương thức 4)
        mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/confirm-cash-payment")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("note", "Thu đủ tiền mặt tại quầy trước khi xuất VAT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.order.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.order.actualPaymentMethod").value("CASH"));

        // Chuyển đơn tới COMPLETED -> cộng điểm 1% và tự động phát hành Hóa đơn VAT (ISSUED)!
        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("nextStatus", "PREPARING"))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("nextStatus", "READY_FOR_PICKUP"))))
                .andExpect(status().isOk());
        MvcResult completedRes = mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("nextStatus", "COMPLETED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vatInvoice.status").value("ISSUED"))
                .andExpect(jsonPath("$.data.loyaltyPointsEarned").value(greaterThan(0)))
                .andReturn();

        long vatInvoiceId = objectMapper.readTree(completedRes.getResponse().getContentAsString())
                .get("data").get("vatInvoice").get("id").asLong();

        mockMvc.perform(get("/api/v1/vat/invoices/" + vatInvoiceId + "/pdf"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("0100109106")));

        mockMvc.perform(get("/api/v1/vat/invoices/" + vatInvoiceId + "/xml"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<HDon>")));
    }

    // =========================================================================
    // 8. CN 31..36, CN 39 & CN 41: VERIFIED REVIEWS, CUSTOMER 360, DASHBOARD KPI, 3PL & 30-DAY RMA
    // =========================================================================

    @Test
    @DisplayName("CN 31, 32, 33, 34: Đánh giá xác thực đơn COMPLETED, sửa tối đa 1 lần / 7 ngày & Admin kiểm duyệt")
    void cn31_to_34_verifiedReviewEditLimitAndAdminModeration() throws Exception {
        Store store1 = storeRepository.findById(1L).orElseThrow();
        Product accProduct = productRepository.findAll().stream()
                .filter(p -> "ACCESSORY".equals(p.getProductType()) && Boolean.TRUE.equals(p.getIsActive()))
                .findFirst().orElseThrow();
        ProductSku sku = productSkuRepository.save(ProductSku.builder()
                .product(accProduct)
                .skuCode("REV-SKU-" + System.nanoTime())
                .name("Ốp lưng Đánh giá Test")
                .listPrice(new BigDecimal("390000"))
                .salePrice(new BigDecimal("290000"))
                .weightGrams(80)
                .isActive(true)
                .build());
        storeInventoryRepository.save(StoreInventory.builder()
                .store(store1).sku(sku).quantity(3).reservedQuantity(0).transferHoldQuantity(0).build());

        // Tạo đơn tại quầy POS (tự động COMPLETED & PAID) cho customerUser
        MvcResult posRes = mockMvc.perform(post("/api/v1/pos/orders")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "storeId", 1L,
                                "customerIdentifier", "0976137402",
                                "customerName", customerUser.getFullName(),
                                "customerPhone", "0976137402",
                                "paymentMethod", "CASH",
                                "items", List.of(jsonMap("skuId", sku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        long orderItemId = objectMapper.readTree(posRes.getResponse().getContentAsString())
                .get("data").get("items").get(0).get("id").asLong();

        // Upload ảnh thực tế đính kèm đánh giá
        byte[] tinyPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        MockMultipartFile mediaFile = new MockMultipartFile("file", "review-photo.png", "image/png", tinyPng);
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/reviews/upload-media")
                        .file(mediaFile)
                        .header("Authorization", customerBearer))
                .andExpect(status().isOk())
                .andReturn();
        String mediaUrl = objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .get("data").get("mediaUrl").asText();

        // Gửi đánh giá 5 sao
        MvcResult revRes = mockMvc.perform(post("/api/v1/reviews")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderItemId", orderItemId,
                                "rating", 5,
                                "content", "Sản phẩm hoàn thiện cực kỳ chắc chắn, cầm rất êm tay!",
                                "media", List.of(jsonMap("mediaUrl", mediaUrl, "mediaType", "IMAGE"))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.isVerifiedPurchase").value(true))
                .andReturn();

        long reviewId = objectMapper.readTree(revRes.getResponse().getContentAsString())
                .get("data").get("id").asLong();

        // Sửa đánh giá lần 1 -> Thành công!
        mockMvc.perform(put("/api/v1/reviews/" + reviewId)
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "rating", 4,
                                "content", "Cập nhật sau 2 ngày dùng: Rất tốt, đáng tiền trong tầm giá!"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.editCount").value(1));

        // Cố sửa đánh giá lần 2 -> Bị chặn 409 (giới hạn tối đa 1 lần)!
        mockMvc.perform(put("/api/v1/reviews/" + reviewId)
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "rating", 3,
                                "content", "Cố tình chỉnh sửa lần thứ hai vượt quá giới hạn."
                        ))))
                .andExpect(status().isConflict());

        // Admin kiểm duyệt ẩn đánh giá -> thành công
        mockMvc.perform(patch("/api/v1/admin/reviews/" + reviewId + "/moderate")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "moderationStatus", "HIDDEN",
                                "moderationReason", "Kiểm duyệt thử nghiệm"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.moderationStatus").value("HIDDEN"));
    }

    @Test
    @DisplayName("CN 35, CN 36, CN 39 & CN 41: Vận đơn 3PL + Webhook Idempotency + RMA 1-trong-2 máy PARTIALLY_REFUNDED + Customer 360 & Dashboard Excel")
    void cn35_cn36_cn39_cn41_endToEndShippingRmaCustomer360AndDashboardExcel() throws Exception {
        Store store1 = storeRepository.findById(1L).orElseThrow();
        Product phoneProduct = productRepository.findAll().stream()
                .filter(p -> "PHONE".equals(p.getProductType()) && Boolean.TRUE.equals(p.getRequiresSerial()))
                .findFirst().orElseThrow();

        ProductSku phoneSku = productSkuRepository.save(ProductSku.builder()
                .product(phoneProduct)
                .skuCode("RMA-3PL-" + System.nanoTime())
                .name("Điện thoại 3PL & RMA Test")
                .listPrice(new BigDecimal("20000000"))
                .salePrice(new BigDecimal("18000000"))
                .weightGrams(230)
                .isActive(true)
                .build());

        storeInventoryRepository.save(StoreInventory.builder()
                .store(store1).sku(phoneSku).quantity(3).reservedQuantity(0).transferHoldQuantity(0).build());

        String soldImei1 = String.format("3577660%08d", System.nanoTime() % 100_000_000L);
        String soldImei2 = String.format("3577661%08d", System.nanoTime() % 100_000_000L);
        String spareImei3 = String.format("3577662%08d", System.nanoTime() % 100_000_000L);
        productSerialRepository.save(ProductSerial.builder().sku(phoneSku).currentStoreId(1L).serialNumber(soldImei1).status("IN_STOCK").build());
        productSerialRepository.save(ProductSerial.builder().sku(phoneSku).currentStoreId(1L).serialNumber(soldImei2).status("IN_STOCK").build());
        productSerialRepository.save(ProductSerial.builder().sku(phoneSku).currentStoreId(1L).serialNumber(spareImei3).status("IN_STOCK").build());

        // 1. Đặt đơn DELIVERY gồm 2 chiếc điện thoại
        MvcResult ordRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "orderChannel", "DELIVERY",
                                "preferredStoreId", 1L,
                                "carrierCode", "GHN",
                                "recipientName", customerUser.getFullName(),
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "99 Lê Lợi",
                                "latitude", 10.7730,
                                "longitude", 106.7000,
                                "paymentMethod", "COD",
                                "items", List.of(jsonMap("skuId", phoneSku.getId(), "quantity", 2))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode ordJson = objectMapper.readTree(ordRes.getResponse().getContentAsString()).get("data");
        long orderId = ordJson.get("id").asLong();
        long orderItemId = ordJson.get("items").get(0).get("id").asLong();

        // 2. Nhân viên quét đủ 2 mã IMEI và đẩy vận đơn sang GHN (CN 41)
        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("nextStatus", "PREPARING"))))
                .andExpect(status().isOk());

        for (String im : List.of(soldImei1, soldImei2)) {
            mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/items/" + orderItemId + "/serials")
                            .header("Authorization", staffStore1Bearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(jsonMap("serialNumber", im))))
                    .andExpect(status().isOk());
        }

        MvcResult pushRes = mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/push-3pl")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("carrierCode", "GHN", "markOrderShipping", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("SHIPPING"))
                .andExpect(jsonPath("$.data.shipment.trackingCode").isNotEmpty())
                .andReturn();

        JsonNode shipmentJson = objectMapper.readTree(pushRes.getResponse().getContentAsString())
                .get("data").get("shipment");
        long shipmentId = shipmentJson.get("id").asLong();
        String trackingCode = shipmentJson.get("trackingCode").asText();

        // Kiểm tra in tem vận đơn A6 có mã vạch
        mockMvc.perform(get("/api/v1/shipments/" + shipmentId + "/label")
                        .header("Authorization", staffStore1Bearer))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(trackingCode)));

        // Webhook sai secret bị chặn 401
        mockMvc.perform(post("/api/v1/webhooks/3pl/GHN")
                        .header("X-Webhook-Secret", "wrong-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "webhook_event_id", "EVT-FAIL-SEC",
                                "tracking_code", trackingCode,
                                "status", "delivered"
                        ))))
                .andExpect(status().isUnauthorized());

        // Webhook hợp lệ DELIVERED -> đơn tự chuyển COMPLETED & PAID, kích hoạt bảo hành cả 2 máy!
        String eventId = "EVT-GHN-DELIV-" + System.nanoTime();
        mockMvc.perform(post("/api/v1/webhooks/3pl/GHN")
                        .header("X-Webhook-Secret", "test-only-local-3pl-webhook-key-2026")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "webhook_event_id", eventId,
                                "tracking_code", trackingCode,
                                "status", "delivered",
                                "location", "Bưu cục Quận 1 đã giao thành công"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.idempotentDuplicate").value(false));

        // Bắn lặp lại đúng eventId đó -> idempotentDuplicate = true!
        mockMvc.perform(post("/api/v1/webhooks/3pl/GHN")
                        .header("X-Webhook-Secret", "test-only-local-3pl-webhook-key-2026")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "webhook_event_id", eventId,
                                "tracking_code", trackingCode,
                                "status", "delivered"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentDuplicate").value(true));

        // 3. CN 39: Đổi 1-1 cho chiếc máy thứ 1 (soldImei1 -> spareImei3)
        mockMvc.perform(post("/api/v1/rma")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "storeId", 1L,
                                "defectiveImei", soldImei1,
                                "rmaType", "EXCHANGE_SAME_SKU",
                                "defectReason", "Lỗi sọc màn hình phần cứng trong 30 ngày",
                                "replacementImei", spareImei3
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.replacementImei").value(spareImei3));

        ProductSerial oldSerial = productSerialRepository.findBySerialNumberWithSkuAndProduct(soldImei1).orElseThrow();
        assertThat(oldSerial.getStatus()).isEqualTo("RETURNED_DEFECTIVE");
        assertThat(oldSerial.getReplacedBySerialId()).isNotNull();

        // Trả hàng hoàn tiền riêng chiếc thứ 2 (soldImei2) trong đơn 2 máy -> chuyển REFUND_PENDING, sau đó Kế toán Admin xác nhận PARTIALLY_REFUNDED!
        MvcResult rmaRefundRes = mockMvc.perform(post("/api/v1/rma")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "storeId", 1L,
                                "defectiveImei", soldImei2,
                                "rmaType", "RETURN_REFUND",
                                "defectReason", "Lỗi mất nguồn tự nhiên, khách yêu cầu hoàn tiền 1 máy"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.orderPaymentStatus").value("REFUND_PENDING"))
                .andReturn();

        BigDecimal proposedRefund = new BigDecimal(
                objectMapper.readTree(rmaRefundRes.getResponse().getContentAsString())
                        .get("data").get("refundAmount").asText()
        );

        mockMvc.perform(post("/api/v1/admin/orders/" + orderId + "/process-refund")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "refundType", "PARTIALLY_REFUNDED",
                                "refundAmount", proposedRefund,
                                "bankReferenceCode", "REF-RMA-" + System.nanoTime(),
                                "note", "Hoàn tiền 01 máy lỗi bảo hành 30 ngày"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PARTIALLY_REFUNDED"))
                .andExpect(jsonPath("$.data.orderStatus").value("COMPLETED"));

        // 4. CN 35: Admin Customer 360 khóa bảo vệ định danh gốc (cố sửa SĐT bị chặn 400!)
        mockMvc.perform(get("/api/v1/admin/customers/" + customerUser.getId())
                        .header("Authorization", adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.devices.length()").value(greaterThanOrEqualTo(1)));

        mockMvc.perform(patch("/api/v1/admin/customers/" + customerUser.getId() + "/care-notes")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "customerTags", "Khách VIP",
                                "phoneNumber", "0999999999"
                        ))))
                .andExpect(status().isBadRequest());

        // 5. CN 36: Báo cáo Dashboard KPI & Xuất tệp Excel (.xlsx) hợp lệ
        mockMvc.perform(get("/api/v1/admin/dashboard/kpi").header("Authorization", adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.realizedNetRevenue").exists());

        MvcResult xlsxRes = mockMvc.perform(get("/api/v1/admin/dashboard/export-excel")
                        .header("Authorization", adminBearer))
                .andExpect(status().isOk())
                .andReturn();

        byte[] xlsxBytes = xlsxRes.getResponse().getContentAsByteArray();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
            assertThat(wb.getNumberOfSheets()).isGreaterThanOrEqualTo(2);
        }
    }
}
