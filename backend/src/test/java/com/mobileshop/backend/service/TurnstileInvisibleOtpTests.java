package com.mobileshop.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.entity.OtpPurpose;
import com.mobileshop.backend.entity.OtpRequest;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.OtpRequestRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "otp.login-provider=dev_mode"
})
class TurnstileInvisibleOtpTests {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private OtpRequestRepository otpRequestRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    @DisplayName("Turnstile Invisible: trả đúng khóa thử nghiệm Invisible (1x...BB) ở chế độ dev")
    void shouldReturnInvisibleTestKeyInDevConfig() throws Exception {
        mockMvc.perform(get("/api/v1/auth/turnstile-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.siteKey").value("1x00000000000000000000BB"))
                .andExpect(jsonPath("$.data.usingTestKey").value(true))
                .andExpect(jsonPath("$.data.widgetMode").value("invisible"));
    }

    @Test
    @DisplayName("Turnstile Invisible: kiểm tra gửi OTP lần đầu, từ chối token lỗi và gửi lại OTP sau 60s")
    void shouldVerifyTurnstileOnInitialSendAndResendOtp() throws Exception {
        String phone = "0939778899";

        // 1. Token Turnstile lỗi phải bị chặn trước khi sinh OTP
        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", phone,
                                "turnstileToken", "INVALID_TURNSTILE_TOKEN",
                                "deviceFingerprint", "fp_invisible_test_1"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TURNSTILE_VERIFICATION_FAILED"));

        assertThat(otpRequestRepository.findTopByPhoneNumberAndPurposeOrderByCreatedAtDesc(phone, OtpPurpose.LOGIN))
                .isEmpty();

        // 2. Gửi OTP lần đầu thành công với token Turnstile Invisible hợp lệ
        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", phone,
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", "fp_invisible_test_1"
                        ))))
                .andExpect(status().isOk());

        OtpRequest firstOtp = otpRequestRepository
                .findTopByPhoneNumberAndPurposeOrderByCreatedAtDesc(phone, OtpPurpose.LOGIN)
                .orElseThrow();
        assertThat(firstOtp.getTurnstileVerified()).isTrue();

        // 3. Mô phỏng đã qua 65 giây -> Gửi lại mã OTP với token Turnstile mới phải thành công
        jdbcTemplate.update(
                "UPDATE otp_requests SET created_at = NOW() - INTERVAL '65 seconds' WHERE id = ?",
                firstOtp.getId()
        );
        entityManager.clear();

        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", phone,
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", "fp_invisible_test_1"
                        ))))
                .andExpect(status().isOk());

        OtpRequest resentOtp = otpRequestRepository
                .findTopByPhoneNumberAndPurposeOrderByCreatedAtDesc(phone, OtpPurpose.LOGIN)
                .orElseThrow();
        assertThat(resentOtp.getId()).isNotEqualTo(firstOtp.getId());
        assertThat(resentOtp.getTurnstileVerified()).isTrue();

        entityManager.clear();
        OtpRequest invalidatedFirstOtp = otpRequestRepository.findById(firstOtp.getId()).orElseThrow();
        assertThat(invalidatedFirstOtp.getIsUsed()).isTrue();
    }

    @Test
    @DisplayName("Turnstile Invisible: tách biệt nghiêm ngặt khóa thử nghiệm khỏi môi trường Production")
    void shouldRejectDummyKeysInProductionProfile() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");

        TurnstileService prodService = new TurnstileService(prodEnv);
        ReflectionTestUtils.setField(prodService, "enabled", true);
        ReflectionTestUtils.setField(prodService, "siteKey", "1x00000000000000000000BB");
        ReflectionTestUtils.setField(prodService, "secretKey", "1x0000000000000000000000000000000AA");
        ReflectionTestUtils.setField(prodService, "widgetMode", "invisible");

        Map<String, Object> clientConfig = prodService.getClientConfig();
        assertThat(clientConfig.get("siteKey")).isEqualTo("");
        assertThat(clientConfig.get("usingTestKey")).isEqualTo(false);

        assertThatThrownBy(() -> prodService.verifyTurnstileToken("some-token", "127.0.0.1"))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo("TURNSTILE_PROD_KEY_MISSING");
    }
}
