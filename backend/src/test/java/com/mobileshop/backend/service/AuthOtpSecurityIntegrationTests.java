package com.mobileshop.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.entity.OtpPurpose;
import com.mobileshop.backend.entity.OtpRequest;
import com.mobileshop.backend.repository.OtpRequestRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AuthOtpSecurityIntegrationTests {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private OtpRequestRepository otpRequestRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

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
    @DisplayName("Chuẩn hóa SĐT Việt Nam (+84 -> 0), từ chối đầu số không hợp lệ và không lộ OTP trong API response")
    void shouldNormalizeVietnamPhoneAndRejectInvalidPrefixWithoutLeakingOtp() throws Exception {
        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", "0111111111",
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", "fp_sec_invalid_1"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PHONE_NUMBER"));

        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", "0281234567",
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", "fp_sec_invalid_2"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PHONE_NUMBER"));

        MvcResult sendRes = mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", "+84939887766",
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", "fp_sec_norm_1"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("0939887766")))
                .andReturn();

        String rawResponse = sendRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        OtpRequest saved = otpRequestRepository
                .findTopByPhoneNumberAndPurposeAndIsUsedFalseOrderByCreatedAtDesc("0939887766", OtpPurpose.LOGIN)
                .orElseThrow();
        assertThat(saved.getOtpHash()).startsWith("$2");
        assertThat(rawResponse).doesNotContain(saved.getOtpHash());
    }

    @Test
    @DisplayName("Vô hiệu hóa OTP cũ khi cấp OTP mới và chặn dùng lại OTP đã xác thực")
    void shouldInvalidateOldOtpOnResendAndPreventReplayAfterSuccess() throws Exception {
        String phone = "0939665544";

        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", phone,
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", "fp_sec_replay_1"
                        ))))
                .andExpect(status().isOk());

        OtpRequest firstOtp = otpRequestRepository
                .findTopByPhoneNumberAndPurposeAndIsUsedFalseOrderByCreatedAtDesc(phone, OtpPurpose.LOGIN)
                .orElseThrow();
        firstOtp.setOtpHash(passwordEncoder.encode("111222"));
        otpRequestRepository.saveAndFlush(firstOtp);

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
                                "deviceFingerprint", "fp_sec_replay_1"
                        ))))
                .andExpect(status().isOk());

        OtpRequest reloadedFirst = otpRequestRepository.findById(firstOtp.getId()).orElseThrow();
        assertThat(reloadedFirst.getIsUsed()).isTrue();

        OtpRequest secondOtp = otpRequestRepository
                .findTopByPhoneNumberAndPurposeAndIsUsedFalseOrderByCreatedAtDesc(phone, OtpPurpose.LOGIN)
                .orElseThrow();
        assertThat(secondOtp.getId()).isNotEqualTo(firstOtp.getId());
        secondOtp.setOtpHash(passwordEncoder.encode("333444"));
        otpRequestRepository.saveAndFlush(secondOtp);

        // Mã OTP cũ (111222) không còn hợp lệ
        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", phone,
                                "otpCode", "111222"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_INVALID"));

        // Mã OTP mới (333444) xác thực thành công 1 lần
        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", "+84939665544",
                                "otpCode", "333444"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty());

        // Dùng lại mã vừa xác thực phải bị từ chối
        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", phone,
                                "otpCode", "333444"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_NOT_FOUND"));
    }

    @Test
    @DisplayName("Giới hạn tối đa 5 lần nhập sai OTP và từ chối OTP đã hết hạn (> 5 phút)")
    void shouldLockAfterFiveFailedAttemptsAndRejectExpiredOtp() throws Exception {
        String phoneLock = "0939111000";
        otpRequestRepository.saveAndFlush(OtpRequest.builder()
                .phoneNumber(phoneLock)
                .purpose(OtpPurpose.LOGIN)
                .otpHash(passwordEncoder.encode("888999"))
                .provider("dev_mode")
                .attemptCount((short) 0)
                .maxAttempts((short) 5)
                .isUsed(false)
                .expiresAt(Instant.now().plusSeconds(300))
                .build());

        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(post("/api/v1/auth/verify-otp")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "phoneNumber", phoneLock,
                                    "otpCode", "00000" + i
                            ))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("OTP_INVALID"));
        }

        // Lần sai thứ 5 khóa OTP
        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", phoneLock,
                                "otpCode", "000005"
                        ))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_LOCKED"));

        // Sau khi khóa, nhập đúng mã vẫn bị từ chối
        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", phoneLock,
                                "otpCode", "888999"
                        ))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_LOCKED"));

        // Kiểm tra OTP hết hạn quá 5 phút
        String phoneExp = "0939222000";
        otpRequestRepository.saveAndFlush(OtpRequest.builder()
                .phoneNumber(phoneExp)
                .purpose(OtpPurpose.LOGIN)
                .otpHash(passwordEncoder.encode("555666"))
                .provider("dev_mode")
                .attemptCount((short) 0)
                .maxAttempts((short) 5)
                .isUsed(false)
                .expiresAt(Instant.now().minusSeconds(5))
                .build());

        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", phoneExp,
                                "otpCode", "555666"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
    }

    @Test
    @DisplayName("Chặn vượt quá 5 OTP/ngày trên cùng IP kể cả khi đổi deviceFingerprint liên tục")
    void shouldEnforceDailyIpLimitEvenWhenDeviceFingerprintRotates() throws Exception {
        String attackerIp = "203.113.10.55";
        for (int i = 1; i <= 5; i++) {
            otpRequestRepository.saveAndFlush(OtpRequest.builder()
                    .phoneNumber("093811100" + i)
                    .purpose(OtpPurpose.LOGIN)
                    .otpHash(passwordEncoder.encode("123456"))
                    .provider("dev_mode")
                    .ipAddress(attackerIp)
                    .deviceFingerprint("fp_old_" + i)
                    .turnstileVerified(true)
                    .attemptCount((short) 0)
                    .maxAttempts((short) 5)
                    .isUsed(false)
                    .expiresAt(Instant.now().plusSeconds(300))
                    .build());
        }

        mockMvc.perform(post("/api/v1/auth/send-otp")
                        .header("X-Forwarded-For", attackerIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", "0938111099",
                                "turnstileToken", "XXXX.DUMMY.TOKEN.XXXX",
                                "deviceFingerprint", "fp_completely_new_999"
                        ))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_IP_DAILY_LIMIT"));
    }
}
