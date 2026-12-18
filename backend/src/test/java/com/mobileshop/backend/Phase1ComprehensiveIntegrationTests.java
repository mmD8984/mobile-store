package com.mobileshop.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.service.JwtService;
import com.mobileshop.backend.util.ImeiValidator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.io.ByteArrayOutputStream;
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
 * Bộ kiểm thử tích hợp toàn diện Giai đoạn 1 (22 chức năng: CN01..CN20, CN37, CN44)
 * Chạy trực tiếp trên PostgreSQL 17 (mobile_store_db) với @Transactional tự động rollback cuối mỗi test
 * nhằm bảo toàn 100% dữ liệu thực có sẵn.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "otp.login-provider=dev_mode"
})
class Phase1ComprehensiveIntegrationTests {

    @Autowired
    private WebApplicationContext context;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OtpRequestRepository otpRequestRepository;

    @Autowired
    private StoreInventoryRepository storeInventoryRepository;

    @Autowired
    private ProductSkuRepository productSkuRepository;

    @Autowired
    private ProductSerialRepository productSerialRepository;

    @Autowired
    private SupplierRepository supplierRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    private User customerUser;
    private User staffStore1;
    private User adminUser;

    private String customerBearer;
    private String staffStore1Bearer;
    private String adminBearer;

    private static Map<String, Object> jsonMap(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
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
        adminUser = userRepository.findByPhoneNumber("0901000001").orElseThrow();

        customerBearer = "Bearer " + jwtService.generateToken(customerUser);
        staffStore1Bearer = "Bearer " + jwtService.generateToken(staffStore1);
        adminBearer = "Bearer " + jwtService.generateToken(adminUser);
    }

    // =========================================================================
    // 1. CN 01 & CN 44: OTP LOGIN, LOGOUT TOKEN REVOCATION, RATE LIMIT & GEOCODING CACHE
    // =========================================================================

    @Test
    @DisplayName("CN01 & CN44: Đăng nhập OTP SĐT mới + Turnstile + Đăng xuất thu hồi JWT tức thì")
    void cn01_cn44_phoneOtpLoginAndLogoutRevokesJwt() throws Exception {
        String testPhone = "0939112233";

        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "phoneNumber", testPhone,
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", "fp_test_cn01_success"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200));

        OtpRequest savedOtp = otpRequestRepository
                .findTopByPhoneNumberAndPurposeAndIsUsedFalseOrderByCreatedAtDesc(testPhone, OtpPurpose.LOGIN)
                .orElseThrow();
        savedOtp.setOtpHash(passwordEncoder.encode("654321"));
        otpRequestRepository.saveAndFlush(savedOtp);

        MvcResult verifyRes = mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "phoneNumber", testPhone,
                                "otpCode", "654321"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.phoneNumber").value(testPhone))
                .andExpect(jsonPath("$.data.user.accountType").value("PHONE"))
                .andExpect(jsonPath("$.data.user.email").value(nullValue()))
                .andExpect(jsonPath("$.data.user.role").value("CUSTOMER"))
                .andReturn();

        JsonNode json = objectMapper.readTree(verifyRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        String freshToken = json.path("data").path("accessToken").asText();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + freshToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.phoneNumber").value(testPhone));

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + freshToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + freshToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("CN44: Chặn gửi lại OTP trong vòng 60 giây (HTTP 429)")
    void cn44_shouldBlockOtpResendWithin60Seconds() throws Exception {
        String testPhone = "0939445566";
        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "phoneNumber", testPhone,
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", "fp_cooldown_1"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "phoneNumber", testPhone,
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", "fp_cooldown_2"
                        ))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_COOLDOWN"));
    }

    @Test
    @DisplayName("CN44: Chặn thiết bị yêu cầu quá 5 mã OTP/ngày (HTTP 429)")
    void cn44_shouldEnforceMax5OtpPerDayPerDevice() throws Exception {
        String deviceFp = "fp_spam_device_daily_test";
        for (int i = 1; i <= 5; i++) {
            otpRequestRepository.save(OtpRequest.builder()
                    .phoneNumber("093800000" + i)
                    .purpose(OtpPurpose.LOGIN)
                    .otpHash(passwordEncoder.encode("123456"))
                    .provider("dev_mode")
                    .ipAddress("10.0.0.99")
                    .deviceFingerprint(deviceFp)
                    .turnstileVerified(true)
                    .attemptCount((short) 0)
                    .maxAttempts((short) 5)
                    .isUsed(false)
                    .expiresAt(Instant.now().plusSeconds(300))
                    .build());
        }
        otpRequestRepository.flush();

        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "phoneNumber", "0938000099",
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", deviceFp
                        ))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_DEVICE_DAILY_LIMIT"));
    }

    @Test
    @DisplayName("CN44: Bộ nhớ đệm Geocoding Cache trên PostgreSQL tăng hit_count ở lần truy vấn thứ 2")
    void cn44_geocodingCacheShouldHitOnSecondCall() throws Exception {
        String address = "Khu phố 6, Phường Linh Trung, TP. Thủ Đức, TP. Hồ Chí Minh";

        mockMvc.perform(get("/api/v1/geocoding/forward").param("address", address))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fromCache").value(false))
                .andExpect(jsonPath("$.data.hitCount").value(1));

        mockMvc.perform(get("/api/v1/geocoding/forward").param("address", address))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fromCache").value(true))
                .andExpect(jsonPath("$.data.hitCount").value(2));
    }

    // =========================================================================
    // 2. CN 02: PROFILE IMMUTABLE IDENTITY & ADDRESS BOOK
    // =========================================================================

    @Test
    @DisplayName("CN02: Cập nhật hồ sơ giữ nguyên SĐT gốc, thêm 2 địa chỉ & xóa địa chỉ không mặc định")
    void cn02_profileUpdateAndAddressBookLifecycle() throws Exception {
        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "fullName", "Trần Văn Hà (Updated)",
                                "dateOfBirth", "2003-08-15"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Trần Văn Hà (Updated)"))
                .andExpect(jsonPath("$.data.phoneNumber").value("0976137402"))
                .andExpect(jsonPath("$.data.email").value(nullValue()));

        MvcResult addr1Res = mockMvc.perform(post("/api/v1/profile/addresses")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "label", "Nhà riêng",
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "TP. Thủ Đức",
                                "ward", "Phường Linh Trung",
                                "streetAddress", "Số 10 Đường số 8",
                                "latitude", 10.8712,
                                "longitude", 106.7918,
                                "isDefault", true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.isDefault").value(true))
                .andReturn();
        long addr1Id = objectMapper.readTree(addr1Res.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        MvcResult addr2Res = mockMvc.perform(post("/api/v1/profile/addresses")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "label", "Văn phòng",
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0988777666",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "115 Nguyễn Huệ",
                                "latitude", 10.7746,
                                "longitude", 106.7036,
                                "isDefault", true
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long addr2Id = objectMapper.readTree(addr2Res.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(patch("/api/v1/profile/addresses/" + addr2Id + "/default")
                        .header("Authorization", customerBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.isDefault").value(true));

        mockMvc.perform(delete("/api/v1/profile/addresses/" + addr1Id)
                        .header("Authorization", customerBearer))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("CN02: Chặn xóa địa chỉ mặc định duy nhất trong sổ địa chỉ")
    void cn02_shouldBlockDeletingSoleDefaultAddress() throws Exception {
        MvcResult addrRes = mockMvc.perform(post("/api/v1/profile/addresses")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "label", "Nhà riêng",
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "TP. Thủ Đức",
                                "ward", "Phường Linh Trung",
                                "streetAddress", "Khu phố 6",
                                "isDefault", true
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long soleId = objectMapper.readTree(addrRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(delete("/api/v1/profile/addresses/" + soleId)
                        .header("Authorization", customerBearer))
                .andExpect(status().isBadRequest());
    }

    // =========================================================================
    // 3. CN 03 & CN 04: RBAC, HARD STORE SCOPE & STANDARDIZED VALIDATION ERRORS
    // =========================================================================

    @Test
    @DisplayName("CN03 & CN20: Kiểm soát phân quyền 3 vai trò (CUSTOMER, STAFF, ADMIN) và khóa cứng phạm vi chi nhánh")
    void cn03_cn20_shouldEnforceRbacAndHardStoreScope() throws Exception {
        // Chưa đăng nhập -> 401
        mockMvc.perform(get("/api/v1/cart"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/pos/catalog"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/stores"))
                .andExpect(status().isUnauthorized());

        // CUSTOMER: Được vào giỏ hàng/hồ sơ, bị chặn khỏi POS/Kho/Admin
        mockMvc.perform(get("/api/v1/cart").header("Authorization", customerBearer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/profile").header("Authorization", customerBearer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/admin/stores").header("Authorization", customerBearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/pos/catalog").header("Authorization", customerBearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/orders/manage").header("Authorization", customerBearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/inventory/stocks").header("Authorization", customerBearer))
                .andExpect(status().isForbidden());

        // STAFF Chi nhánh 1: Được vào POS & Kho chi nhánh 1; bị chặn khỏi Kho chi nhánh 2, Admin và Giỏ hàng khách lẻ
        mockMvc.perform(get("/api/v1/pos/catalog").header("Authorization", staffStore1Bearer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/inventory/stocks")
                        .param("storeId", "1")
                        .header("Authorization", staffStore1Bearer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/inventory/stocks")
                        .param("storeId", "2")
                        .header("Authorization", staffStore1Bearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/stores").header("Authorization", staffStore1Bearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/cart").header("Authorization", staffStore1Bearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/profile").header("Authorization", staffStore1Bearer))
                .andExpect(status().isForbidden());

        // ADMIN: Toàn quyền Admin & Kho mọi chi nhánh; bị chặn khỏi POS của nhân viên quầy và Giỏ hàng khách lẻ
        mockMvc.perform(get("/api/v1/admin/stores").header("Authorization", adminBearer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/inventory/stocks")
                        .param("storeId", "2")
                        .header("Authorization", adminBearer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/pos/catalog").header("Authorization", adminBearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/cart").header("Authorization", adminBearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/profile").header("Authorization", adminBearer))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CN04: Kiểm tra validate SĐT sai định dạng trả fieldErrors chuẩn và không rò rỉ stack trace")
    void cn04_shouldReturnStructuredValidationErrorWithoutStackTrace() throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phoneNumber\":\"12345\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.phoneNumber").exists())
                .andReturn();

        String body = res.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).doesNotContain("java.lang.", "org.springframework.");
    }

    // =========================================================================
    // 4. CN 05, CN 06, CN 07: SEARCH, MULTI-FILTER, PAGINATION & PRODUCT GALLERY
    // =========================================================================

    @Test
    @DisplayName("CN05, CN06, CN07: Tìm kiếm đa tiêu chí, phân trang /products/paged và xem chi tiết ảnh/SKU")
    void cn05_cn06_cn07_searchFilterPagedAndProductDetail() throws Exception {
        mockMvc.perform(get("/api/v1/products/paged")
                        .param("productType", "PHONE")
                        .param("minPrice", "20000000")
                        .param("inStock", "true")
                        .param("sortBy", "PRICE_ASC")
                        .param("page", "0")
                        .param("size", "8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", not(empty())))
                .andExpect(jsonPath("$.data.totalElements", greaterThan(0)));

        mockMvc.perform(get("/api/v1/products/iphone-16-pro-max-vna"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requiresSerial").value(true))
                .andExpect(jsonPath("$.data.images", hasSize(greaterThanOrEqualTo(5))))
                .andExpect(jsonPath("$.data.skus", hasSize(greaterThanOrEqualTo(5))));
    }

    // =========================================================================
    // 5. CN 08 & CN 09: ADMIN CATEGORY/BRAND SAFE DELETE & PRODUCT/SKU/UPLOAD
    // =========================================================================

    @Test
    @DisplayName("CN08: Tạo & xóa danh mục rỗng thành công; chặn xóa danh mục đang có sản phẩm (HTTP 409)")
    void cn08_adminCategoryCrudAndSafeDeleteConflict() throws Exception {
        MvcResult createCat = mockMvc.perform(post("/api/v1/admin/categories")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "name", "Danh mục Thử nghiệm Rỗng",
                                "displayOrder", 99,
                                "isActive", true
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long emptyCatId = objectMapper.readTree(createCat.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(delete("/api/v1/admin/categories/" + emptyCatId)
                        .header("Authorization", adminBearer))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/admin/categories/1")
                        .header("Authorization", adminBearer))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("CN09: Tạo sản phẩm PHONE tự động ép requiresSerial=true, khởi tạo kho = 0 và hỗ trợ upload ảnh")
    void cn09_adminCreatePhoneEnforcesRequiresSerialAndUploadImage() throws Exception {
        MockMultipartFile imageFile = new MockMultipartFile(
                "file", "test-phone.png", "image/png", new byte[]{(byte) 137, 80, 78, 71}
        );
        mockMvc.perform(multipart("/api/v1/admin/uploads/image")
                        .file(imageFile)
                        .header("Authorization", adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageUrl", startsWith("/uploads/")));

        mockMvc.perform(post("/api/v1/admin/products")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "categoryId", 5,
                                "brandId", 1,
                                "name", "iPhone Test Phase 1 Auto Serial",
                                "productType", "PHONE",
                                "requiresSerial", false,
                                "warrantyMonths", 12,
                                "vatRate", 10,
                                "shortDescription", "Máy kiểm thử CN09",
                                "thumbnailUrl", "/uploads/test-phone.png",
                                "skus", List.of(jsonMap(
                                        "skuCode", "IP-TEST-CN09-128",
                                        "name", "128GB - Đen",
                                        "listPrice", 22990000,
                                        "salePrice", 20990000,
                                        "weightGrams", 190
                                ))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.requiresSerial").value(true))
                .andExpect(jsonPath("$.data.totalAvailableStock").value(0));
    }

    // =========================================================================
    // 6. CN 10, CN 11, CN 13, CN 14, CN 15: CART, HAVERSINE CHECKOUT, VIETQR, CANCEL & REFUND
    // =========================================================================

    @Test
    @DisplayName("CN10, CN11, CN13, CN14, CN15: Giỏ hàng DB -> Đặt VietQR -> Xác nhận PAID -> Khách Hủy -> REFUND_PENDING -> Kế toán Hoàn tiền REFUNDED")
    void cn10_to_cn15_fullCartVietQrCancelAndRefundFlow() throws Exception {
        ProductSku phoneSku = productSkuRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst().orElseThrow();

        StoreInventory invStore1 = storeInventoryRepository
                .findByStoreIdAndSkuIdForUpdate(1L, phoneSku.getId())
                .orElseThrow();
        int initialReserved = invStore1.getReservedQuantity();

        mockMvc.perform(delete("/api/v1/cart").header("Authorization", customerBearer))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "skuId", phoneSku.getId(),
                                "quantity", 1
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(1)));

        mockMvc.perform(post("/api/v1/orders/evaluate-fulfillment")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "latitude", 10.7746,
                                "longitude", 106.7036
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.singleStoreCanFulfillAll").value(true))
                .andExpect(jsonPath("$.data.recommendedStore.storeId").value(1));

        MvcResult checkoutRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "99 Nguyễn Huệ",
                                "latitude", 10.7746,
                                "longitude", 106.7036,
                                "paymentMethod", "VIETQR"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.storeId").value(1))
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.paymentExpiresAt").isNotEmpty())
                .andExpect(jsonPath("$.data.paymentInfo.vietqrImageUrl", containsString("qr.sepay.vn")))
                .andReturn();

        long orderId = objectMapper.readTree(checkoutRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        StoreInventory afterOrderInv = storeInventoryRepository
                .findByStoreIdAndSkuIdForUpdate(1L, phoneSku.getId()).orElseThrow();
        assertThat(afterOrderInv.getReservedQuantity()).isEqualTo(initialReserved + 1);

        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/confirm-payment")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "gatewayTransactionId", "FT-TEST-VIETQR-001",
                                "note", "Đã nhận đủ tiền chuyển khoản"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"));

        mockMvc.perform(post("/api/v1/orders/my-orders/" + orderId + "/cancel")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "cancelReason", "Đổi sang màu khác"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("REFUND_PENDING"));

        StoreInventory afterCancelInv = storeInventoryRepository
                .findByStoreIdAndSkuIdForUpdate(1L, phoneSku.getId()).orElseThrow();
        assertThat(afterCancelInv.getReservedQuantity()).isEqualTo(initialReserved);

        mockMvc.perform(post("/api/v1/admin/orders/" + orderId + "/process-refund")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "refundType", "REFUNDED",
                                "bankReferenceCode", "REF-TEST-001",
                                "note", "Đã chuyển khoản hoàn tiền 100% cho khách"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("REFUNDED"));
    }

    @Test
    @DisplayName("CN11: Khi hàng nằm rải rác ở 2 chi nhánh khác nhau, chặn đặt gộp (409) và gợi ý Tách giỏ theo chi nhánh")
    void cn11_shouldSuggestSplitCartAndBlockMixedBranchOrder() throws Exception {
        List<ProductSku> skus = productSkuRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .limit(2)
                .toList();
        ProductSku skuA = skus.get(0);
        ProductSku skuB = skus.get(1);

        for (StoreInventory inv : storeInventoryRepository.findBySkuIdInAndActiveStores(List.of(skuA.getId(), skuB.getId()))) {
            if (inv.getSku().getId().equals(skuA.getId())) {
                inv.setQuantity(inv.getStore().getId() == 1L ? inv.getReservedQuantity() + 3 : inv.getReservedQuantity());
            } else {
                inv.setQuantity(inv.getStore().getId() == 2L ? inv.getReservedQuantity() + 3 : inv.getReservedQuantity());
            }
            storeInventoryRepository.save(inv);
        }
        storeInventoryRepository.flush();

        mockMvc.perform(post("/api/v1/orders/evaluate-fulfillment")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "latitude", 10.7746,
                                "longitude", 106.7036,
                                "items", List.of(
                                        jsonMap("skuId", skuA.getId(), "quantity", 1),
                                        jsonMap("skuId", skuB.getId(), "quantity", 1)
                                )
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.chainHasEnoughStock").value(true))
                .andExpect(jsonPath("$.data.singleStoreCanFulfillAll").value(false))
                .andExpect(jsonPath("$.data.requiresSplitCartByStore").value(true))
                .andExpect(jsonPath("$.data.splitCartSuggestions", hasSize(2)));

        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "10 Lê Lợi",
                                "latitude", 10.7746,
                                "longitude", 106.7036,
                                "paymentMethod", "COD",
                                "items", List.of(
                                        jsonMap("skuId", skuA.getId(), "quantity", 1),
                                        jsonMap("skuId", skuB.getId(), "quantity", 1)
                                )
                        ))))
                .andExpect(status().isConflict());
    }

    // =========================================================================
    // 7. CN 16 & CN 12: FULFILLMENT 1-N IMEIs, COMPLETED WARRANTY & DELIVERY_FAILED RESTOCK
    // =========================================================================

    @Test
    @DisplayName("CN16 & CN12: Đơn mua 2 máy (N=2 IMEI) -> Quét đủ 2 IMEI -> SHIPPING -> COMPLETED trừ kho & tra cứu Bảo hành 2 IMEI")
    void cn16_cn12_fulfillMultiQuantityPhoneOrderAndLookupWarranty() throws Exception {
        List<ProductSerial> store1Serials = productSerialRepository.findAll().stream()
                .filter(s -> Long.valueOf(1L).equals(s.getCurrentStoreId())
                        && "IN_STOCK".equals(s.getStatus()))
                .toList();
        Long targetSkuId = store1Serials.get(0).getSku().getId();
        List<String> twoImeis = store1Serials.stream()
                .filter(s -> s.getSku().getId().equals(targetSkuId))
                .map(ProductSerial::getSerialNumber)
                .limit(2)
                .toList();
        assertThat(twoImeis).hasSize(2);

        StoreInventory invBefore = storeInventoryRepository.findByStoreIdAndSkuIdForUpdate(1L, targetSkuId).orElseThrow();
        int qtyBefore = invBefore.getQuantity();

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "preferredStoreId", 1,
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "12 Nguyễn Huệ",
                                "latitude", 10.7746,
                                "longitude", 106.7036,
                                "paymentMethod", "COD",
                                "items", List.of(jsonMap("skuId", targetSkuId, "quantity", 2))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode orderNode = objectMapper.readTree(orderRes.getResponse().getContentAsString()).path("data");
        long orderId = orderNode.path("id").asLong();
        String orderCode = orderNode.path("orderCode").asText();
        long orderItemId = orderNode.path("items").get(0).path("id").asLong();

        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nextStatus\":\"PREPARING\",\"note\":\"Bắt đầu đóng gói\"}"))
                .andExpect(status().isOk());

        for (String imei : twoImeis) {
            mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/items/" + orderItemId + "/serials")
                            .header("Authorization", staffStore1Bearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(jsonMap("serialNumber", imei))))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nextStatus\":\"SHIPPING\",\"note\":\"Đã giao cho Shipper\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canCustomerCancel").value(false));

        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nextStatus\":\"COMPLETED\",\"note\":\"Khách nhận đủ 2 máy\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"));

        StoreInventory invAfter = storeInventoryRepository.findByStoreIdAndSkuIdForUpdate(1L, targetSkuId).orElseThrow();
        assertThat(invAfter.getQuantity()).isEqualTo(qtyBefore - 2);

        mockMvc.perform(get("/api/v1/warranty/lookup")
                        .param("phone", "0976137402")
                        .param("orderCode", orderCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].effectiveWarrantyStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("CN16: Chặn chuyển sang SHIPPING nếu chưa quét đủ N mã IMEI (1/2 máy)")
    void cn16_shouldBlockShippingWhenMissingImeis() throws Exception {
        List<ProductSerial> store1Serials = productSerialRepository.findAll().stream()
                .filter(s -> Long.valueOf(1L).equals(s.getCurrentStoreId())
                        && "IN_STOCK".equals(s.getStatus()))
                .toList();
        Long targetSkuId = store1Serials.get(0).getSku().getId();
        String firstImei = store1Serials.get(0).getSerialNumber();

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "preferredStoreId", 1,
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "12 Nguyễn Huệ",
                                "latitude", 10.7746,
                                "longitude", 106.7036,
                                "paymentMethod", "COD",
                                "items", List.of(jsonMap("skuId", targetSkuId, "quantity", 2))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode orderNode = objectMapper.readTree(orderRes.getResponse().getContentAsString()).path("data");
        long orderId = orderNode.path("id").asLong();
        long orderItemId = orderNode.path("items").get(0).path("id").asLong();

        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nextStatus\":\"PREPARING\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/items/" + orderItemId + "/serials")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("serialNumber", firstImei))))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nextStatus\":\"SHIPPING\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("CN16: Luồng DELIVERY_FAILED quét đối soát đủ 100% IMEI trả máy về IN_STOCK & chuyển đơn sang CANCELLED")
    void cn16_deliveryFailedReturnRestockShouldRestoreSerialToInStock() throws Exception {
        ProductSerial serial = productSerialRepository.findAll().stream()
                .filter(s -> Long.valueOf(1L).equals(s.getCurrentStoreId())
                        && "IN_STOCK".equals(s.getStatus()))
                .findFirst().orElseThrow();

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "preferredStoreId", 1,
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "12 Nguyễn Huệ",
                                "latitude", 10.7746,
                                "longitude", 106.7036,
                                "paymentMethod", "COD",
                                "items", List.of(jsonMap("skuId", serial.getSku().getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode data = objectMapper.readTree(orderRes.getResponse().getContentAsString()).path("data");
        long orderId = data.path("id").asLong();
        long itemId = data.path("items").get(0).path("id").asLong();

        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nextStatus\":\"PREPARING\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/items/" + itemId + "/serials")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap("serialNumber", serial.getSerialNumber()))))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nextStatus\":\"SHIPPING\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/orders/manage/" + orderId + "/status")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nextStatus\":\"DELIVERY_FAILED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/manage/" + orderId + "/confirm-return-restock")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "scannedImeis", List.of(serial.getSerialNumber()),
                                "note", "Shipper trả máy nguyên seal về kho Quận 1"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("CANCELLED"));

        ProductSerial reloaded = productSerialRepository.findById(serial.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo("IN_STOCK");
    }

    // =========================================================================
    // 8. CN 17 & CN 18: STORE DEACTIVATION GUARD, STAFF TRANSFER & IMMEDIATE LOCK
    // =========================================================================

    @Test
    @DisplayName("CN17: Chặn tạm đóng cửa hàng khi chi nhánh đang có đơn hàng chưa hoàn tất (HTTP 409)")
    void cn17_shouldBlockDeactivatingStoreWithActiveOrders() throws Exception {
        ProductSku anySku = productSkuRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst().orElseThrow();

        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "preferredStoreId", 1,
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "12 Nguyễn Huệ",
                                "latitude", 10.7746,
                                "longitude", 106.7036,
                                "paymentMethod", "COD",
                                "items", List.of(jsonMap("skuId", anySku.getId(), "quantity", 1))
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(patch("/api/v1/admin/stores/1/status")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isActive\":false}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("CN18: Admin tạo STAFF, điều chuyển chi nhánh lưu lịch sử & Khóa tài khoản thu hồi JWT ngay lập tức")
    void cn18_createTransferAndLockStaffRevokesJwtImmediately() throws Exception {
        MvcResult createStaffRes = mockMvc.perform(post("/api/v1/admin/staff")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "fullName", "Nguyễn Văn Kho Test",
                                "employeeCode", "EMP-TEST-99",
                                "jobTitle", "Thủ kho chi nhánh",
                                "role", "STAFF",
                                "loginMethod", "PHONE",
                                "phoneNumber", "0903888999",
                                "storeId", 1,
                                "assignmentReason", "Tuyển mới"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.storeId").value(1))
                .andReturn();

        long staffId = objectMapper.readTree(createStaffRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        User newStaffEntity = userRepository.findById(staffId).orElseThrow();
        String newStaffToken = "Bearer " + jwtService.generateToken(newStaffEntity);

        mockMvc.perform(patch("/api/v1/admin/staff/" + staffId + "/transfer-store")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "toStoreId", 2,
                                "reason", "Tăng cường cho chi nhánh Quận 3"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storeId").value(2));

        mockMvc.perform(get("/api/v1/admin/staff/assignments")
                        .param("staffUserId", String.valueOf(staffId))
                        .header("Authorization", adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)));

        mockMvc.perform(patch("/api/v1/admin/staff/" + staffId + "/status")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"LOCKED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("LOCKED"));

        mockMvc.perform(get("/api/v1/pos/catalog")
                        .header("Authorization", newStaffToken))
                .andExpect(status().isUnauthorized());
    }

    // =========================================================================
    // 9. CN 37 & CN 19: EXCEL IMEI GOODS RECEIPT, STOCKTAKE & POS DIRECT DEDUCTION
    // =========================================================================

    @Test
    @DisplayName("CN37 & CN19: Upload Excel IMEI chuẩn Luhn -> Nhập kho +2 -> Bán POS trừ thẳng quantity giữ nguyên reserved_quantity")
    void cn37_cn19_excelGoodsReceiptAndPosDirectStockDeduction() throws Exception {
        ProductSerial refSerial = productSerialRepository.findAll().stream()
                .filter(s -> Long.valueOf(1L).equals(s.getCurrentStoreId()))
                .findFirst().orElseThrow();
        ProductSku phoneSku = productSkuRepository.findById(refSerial.getSku().getId()).orElseThrow();
        Supplier supplier = supplierRepository.findAll().get(0);

        String validImei1 = ImeiValidator.from14DigitsWithCheckDigit("35998877665501");
        String validImei2 = ImeiValidator.from14DigitsWithCheckDigit("35998877665502");
        String invalidLuhnImei = "35998877665500";
        if (ImeiValidator.isValidLuhn15(invalidLuhnImei)) {
            invalidLuhnImei = "35998877665509";
        }

        byte[] xlsxBytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("IMEI");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("sku_code");
            header.createCell(1).setCellValue("imei");

            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue(phoneSku.getSkuCode());
            r1.createCell(1).setCellValue(validImei1);

            Row r2 = sheet.createRow(2);
            r2.createCell(0).setCellValue(phoneSku.getSkuCode());
            r2.createCell(1).setCellValue(validImei2);

            Row r3 = sheet.createRow(3);
            r3.createCell(0).setCellValue(phoneSku.getSkuCode());
            r3.createCell(1).setCellValue(invalidLuhnImei);

            wb.write(bos);
            xlsxBytes = bos.toByteArray();
        }

        MockMultipartFile excelFile = new MockMultipartFile(
                "file", "lo_imei_test.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                xlsxBytes
        );

        mockMvc.perform(multipart("/api/v1/goods-receipts/parse-imei-excel")
                        .file(excelFile)
                        .header("Authorization", staffStore1Bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.validImeis", hasSize(2)))
                .andExpect(jsonPath("$.data.invalidEntries", hasSize(1)));

        StoreInventory invBefore = storeInventoryRepository
                .findByStoreIdAndSkuIdForUpdate(1L, phoneSku.getId()).orElseThrow();
        invBefore.setReservedQuantity(2);
        invBefore.setQuantity(Math.max(invBefore.getQuantity(), 5));
        storeInventoryRepository.saveAndFlush(invBefore);
        int qtyBeforeReceipt = invBefore.getQuantity();

        mockMvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "storeId", 1,
                                "supplierId", supplier.getId(),
                                "note", "Nhập lô 2 máy mới kiểm thử CN37",
                                "items", List.of(jsonMap(
                                        "skuId", phoneSku.getId(),
                                        "quantity", 2,
                                        "unitCost", 20000000,
                                        "imeis", List.of(validImei1, validImei2)
                                ))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.totalQuantity").value(2));

        StoreInventory invAfterReceipt = storeInventoryRepository
                .findByStoreIdAndSkuIdForUpdate(1L, phoneSku.getId()).orElseThrow();
        assertThat(invAfterReceipt.getQuantity()).isEqualTo(qtyBeforeReceipt + 2);
        assertThat(invAfterReceipt.getReservedQuantity()).isEqualTo(2);

        mockMvc.perform(post("/api/v1/pos/orders")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "storeId", 1,
                                "customerName", "Khách lẻ tại quầy Q1",
                                "customerPhone", "0912345678",
                                "paymentMethod", "CASH",
                                "items", List.of(jsonMap(
                                        "skuId", phoneSku.getId(),
                                        "quantity", 1,
                                        "imeis", List.of(validImei1)
                                ))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.orderChannel").value("IN_STORE_POS"))
                .andExpect(jsonPath("$.data.orderStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"));

        StoreInventory invAfterPos = storeInventoryRepository
                .findByStoreIdAndSkuIdForUpdate(1L, phoneSku.getId()).orElseThrow();
        assertThat(invAfterPos.getQuantity()).isEqualTo(qtyBeforeReceipt + 1);
        assertThat(invAfterPos.getReservedQuantity()).isEqualTo(2);

        mockMvc.perform(get("/api/v1/warranty/lookup").param("imei", validImei1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].effectiveWarrantyStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("CN37: Chặn điều chỉnh kiểm kê tồn vật lý thấp hơn số lượng đang giữ chỗ cho đơn Online")
    void cn37_shouldBlockStocktakeBelowReservedQuantity() throws Exception {
        StoreInventory accessoryInv = storeInventoryRepository.findAll().stream()
                .filter(i -> i.getStore().getId() == 1L)
                .findFirst().orElseThrow();
        accessoryInv.setReservedQuantity(4);
        accessoryInv.setQuantity(10);
        storeInventoryRepository.saveAndFlush(accessoryInv);

        mockMvc.perform(post("/api/v1/inventory/stocktake-adjust")
                        .header("Authorization", staffStore1Bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "storeId", 1,
                                "skuId", accessoryInv.getSku().getId(),
                                "newQuantity", 3,
                                "reason", "Kiểm kê sai"
                        ))))
                .andExpect(status().isBadRequest());
    }

    // =========================================================================
    // 10. MULTI-SKU PARENT PRODUCT, COLOR GALLERY, CART LINES & ORDER SNAPSHOTS
    // =========================================================================

    @Test
    @DisplayName("Multi-SKU: Chặn tạo trùng tổ hợp thuộc tính trong cùng sản phẩm cha (409) & quản lý bộ ảnh theo màu")
    void multiSku_adminBlocksDuplicateVariantCombinationAndUpdatesColorGallery() throws Exception {
        MvcResult createProdRes = mockMvc.perform(post("/api/v1/admin/products")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "categoryId", 5,
                                "brandId", 1,
                                "name", "iPhone Kiểm thử Đa Biến Thể",
                                "productType", "PHONE",
                                "warrantyMonths", 12,
                                "vatRate", 10,
                                "shortDescription", "Kiểm thử cha - nhiều SKU",
                                "thumbnailUrl", "/images/products/iphone-15-vna/01-xanh-duong.png",
                                "sourceUrl", "https://cellphones.com.vn/iphone-15.html",
                                "skus", List.of(
                                        jsonMap(
                                                "skuCode", "IP-MV-128-BLUE",
                                                "name", "128GB - Xanh Dương",
                                                "variantAttributes", jsonMap("color", "Xanh Dương", "rom", "128GB"),
                                                "listPrice", 19990000,
                                                "salePrice", 16990000
                                        ),
                                        jsonMap(
                                                "skuCode", "IP-MV-256-BLUE",
                                                "name", "256GB - Xanh Dương",
                                                "variantAttributes", jsonMap("color", "Xanh Dương", "rom", "256GB"),
                                                "listPrice", 22990000,
                                                "salePrice", 19990000
                                        )
                                )
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.minPrice").value(16990000))
                .andExpect(jsonPath("$.data.maxPrice").value(19990000))
                .andExpect(jsonPath("$.data.skus", hasSize(2)))
                .andReturn();

        long newProductId = objectMapper.readTree(createProdRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Thử thêm SKU khác mã nhưng trùng tổ hợp thuộc tính (kể cả viết thường / dùng khóa đồng nghĩa storage) -> 409 Conflict
        mockMvc.perform(post("/api/v1/admin/products/" + newProductId + "/skus")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "skuCode", "IP-MV-128-BLUE-DUP",
                                "name", "Bản trùng 128GB Xanh Dương",
                                "variantAttributes", jsonMap("color", "  xanh dương ", "storage", "128gb"),
                                "listPrice", 19990000,
                                "salePrice", 17500000
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_VARIANT_COMBINATION"));

        // Cập nhật thư viện ảnh đa góc chụp và gán nhãn màu
        mockMvc.perform(put("/api/v1/admin/products/" + newProductId + "/images")
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(List.of(
                                jsonMap(
                                        "imageUrl", "/images/products/iphone-15-vna/01-xanh-duong.png",
                                        "colorLabel", "Xanh Dương",
                                        "isPrimary", true,
                                        "displayOrder", 0
                                ),
                                jsonMap(
                                        "imageUrl", "/images/products/iphone-15-vna/05-den.png",
                                        "colorLabel", "Đen",
                                        "isPrimary", false,
                                        "displayOrder", 1
                                )
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.images", hasSize(2)))
                .andExpect(jsonPath("$.data.images[0].colorLabel").value("Xanh Dương"));
    }

    @Test
    @DisplayName("Multi-SKU Cart & Order Snapshot: 2 SKU cùng sản phẩm cha tạo 2 dòng riêng, chặn SKU hết hàng và bảo toàn snapshot khi Admin đổi giá/tên SKU")
    void multiSku_separateCartOrderLinesOutOfStockCheckAndImmutableOrderSnapshots() throws Exception {
        ProductSku ip15Blue128 = productSkuRepository.findAll().stream()
                .filter(s -> "IP15-128-BLUE".equals(s.getSkuCode()))
                .findFirst().orElseThrow();
        ProductSku ip15Blue256 = productSkuRepository.findAll().stream()
                .filter(s -> "IP15-256-BLUE".equals(s.getSkuCode()))
                .findFirst().orElseThrow();
        ProductSku ip15Black256Out = productSkuRepository.findAll().stream()
                .filter(s -> "IP15-256-BLACK".equals(s.getSkuCode()))
                .findFirst().orElseThrow();

        // Chặn thêm vào giỏ đối với SKU có tồn tại nhưng hết hàng (availableQuantity = 0)
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "skuId", ip15Black256Out.getId(),
                                "quantity", 1
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OUT_OF_STOCK"));

        // Làm sạch giỏ và thêm 2 SKU khác dung lượng của cùng sản phẩm cha iPhone 15 -> phải tách thành 2 dòng riêng biệt
        mockMvc.perform(delete("/api/v1/cart").header("Authorization", customerBearer))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "skuId", ip15Blue128.getId(),
                                "quantity", 1
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "skuId", ip15Blue256.getId(),
                                "quantity", 1
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(2)))
                .andExpect(jsonPath("$.data.items[*].skuCode", containsInAnyOrder("IP15-128-BLUE", "IP15-256-BLUE")));

        StoreInventory inv128Before = storeInventoryRepository
                .findByStoreIdAndSkuIdForUpdate(1L, ip15Blue128.getId()).orElseThrow();
        StoreInventory inv256Before = storeInventoryRepository
                .findByStoreIdAndSkuIdForUpdate(1L, ip15Blue256.getId()).orElseThrow();
        int res128Before = inv128Before.getReservedQuantity();
        int res256Before = inv256Before.getReservedQuantity();

        MvcResult checkoutRes = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", customerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "recipientName", "Trần Văn Hà",
                                "recipientPhone", "0976137402",
                                "province", "TP. Hồ Chí Minh",
                                "district", "Quận 1",
                                "ward", "Phường Bến Nghé",
                                "streetAddress", "101 Đồng Khởi",
                                "latitude", 10.7746,
                                "longitude", 106.7036,
                                "paymentMethod", "COD"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.items", hasSize(2)))
                .andReturn();

        long orderId = objectMapper.readTree(checkoutRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Kiểm tra kho trừ giữ chỗ chính xác theo từng SKU độc lập
        assertThat(storeInventoryRepository.findByStoreIdAndSkuIdForUpdate(1L, ip15Blue128.getId())
                .orElseThrow().getReservedQuantity()).isEqualTo(res128Before + 1);
        assertThat(storeInventoryRepository.findByStoreIdAndSkuIdForUpdate(1L, ip15Blue256.getId())
                .orElseThrow().getReservedQuantity()).isEqualTo(res256Before + 1);

        // Sau khi đặt hàng, Admin đổi tên, mã SKU và tăng giá bán của IP15-128-BLUE
        mockMvc.perform(put("/api/v1/admin/skus/" + ip15Blue128.getId())
                        .header("Authorization", adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(jsonMap(
                                "skuCode", "IP15-128-BLUE-RENAMED",
                                "name", "128GB - Xanh Dương (Giá Mới)",
                                "variantAttributes", jsonMap("color", "Xanh Dương", "rom", "128GB"),
                                "listPrice", 24990000,
                                "salePrice", 21500000,
                                "thumbnailUrl", "/uploads/changed-later.png",
                                "isActive", true
                        ))))
                .andExpect(status().isOk());

        // Đơn hàng lịch sử vẫn phải giữ nguyên mã SKU, tên phiên bản, ảnh và đơn giá tại thời điểm đặt!
        mockMvc.perform(get("/api/v1/orders/my-orders/" + orderId)
                        .header("Authorization", customerBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[*].skuCode", hasItem("IP15-128-BLUE")))
                .andExpect(jsonPath("$.data.items[*].skuNameSnapshot", hasItem("128GB - Xanh Dương")))
                .andExpect(jsonPath("$.data.items[*].unitPrice", hasItem(16990000.0)))
                .andExpect(jsonPath("$.data.items[0].variantAttributesSnapshot.color").value("Xanh Dương"));
    }
}
