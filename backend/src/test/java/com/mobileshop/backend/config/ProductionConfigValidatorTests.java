package com.mobileshop.backend.config;

import com.mobileshop.backend.dto.request.SendOtpRequest;
import com.mobileshop.backend.entity.OtpPurpose;
import com.mobileshop.backend.entity.OtpRequest;
import com.mobileshop.backend.entity.Role;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.entity.UserStatus;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.LoyaltyPointTransactionRepository;
import com.mobileshop.backend.repository.LoyaltyTierRepository;
import com.mobileshop.backend.repository.OtpRequestRepository;
import com.mobileshop.backend.repository.UserRepository;
import com.mobileshop.backend.security.StoreScopeGuard;
import com.mobileshop.backend.service.AuthService;
import com.mobileshop.backend.service.EmailNotificationService;
import com.mobileshop.backend.service.JwtService;
import com.mobileshop.backend.service.LoyaltyService;
import com.mobileshop.backend.service.OtpProvider;
import com.mobileshop.backend.service.SystemConfigService;
import com.mobileshop.backend.service.impl.DevModeOtpProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductionConfigValidatorTests {

    private static final String VALID_JWT = "ProdRandomHs256SigningKeyWithMoreThan32BytesLength2026!!";

    @Test
    @DisplayName("Mục 2.2: ProductionConfigValidator chặn khởi động môi trường prod khi thiếu secret, dùng dev_mode hoặc thiếu Twilio Verify")
    void productionConfigValidator_rejectsMissingSecretsAndDevModeOnProd() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");

        ProductionConfigValidator validator = new ProductionConfigValidator(prodEnv);
        ReflectionTestUtils.setField(validator, "dbPassword", "");
        ReflectionTestUtils.setField(validator, "jwtSecret", "<YOUR_JWT_SECRET>");
        ReflectionTestUtils.setField(validator, "loginOtpProvider", "dev_mode");
        ReflectionTestUtils.setField(validator, "twilioAccountSid", "");
        ReflectionTestUtils.setField(validator, "twilioAuthToken", "");
        ReflectionTestUtils.setField(validator, "twilioVerifyServiceSid", "");
        ReflectionTestUtils.setField(validator, "turnstileEnabled", true);
        ReflectionTestUtils.setField(validator, "turnstileSiteKey", "1x00000000000000000000BB");
        ReflectionTestUtils.setField(validator, "turnstileSecretKey", "1x0000000000000000000000000000000AA");
        ReflectionTestUtils.setField(validator, "sandboxEnabled", true);
        ReflectionTestUtils.setField(validator, "sepayWebhookApiKey", "dev-only-local-sepay-webhook-key-2026");

        assertThatThrownBy(validator::validateConfiguration)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET")
                .hasMessageContaining("DB_PASSWORD")
                .hasMessageContaining("APP_SANDBOX_ENABLED")
                .hasMessageContaining("dev_mode")
                .hasMessageContaining("TWILIO_VERIFY")
                .hasMessageContaining("TWILIO_ACCOUNT_SID")
                .hasMessageContaining("TURNSTILE_SITE_KEY")
                .hasMessageContaining("TURNSTILE_SECRET_KEY")
                .hasMessageContaining("SEPAY_WEBHOOK_API_KEY");

        ReflectionTestUtils.setField(validator, "dbPassword", "StrongProdDbPass#2026");
        ReflectionTestUtils.setField(validator, "jwtSecret", VALID_JWT);
        ReflectionTestUtils.setField(validator, "loginOtpProvider", "TWILIO_VERIFY");
        ReflectionTestUtils.setField(validator, "twilioAccountSid", "AC1234567890abcdef");
        ReflectionTestUtils.setField(validator, "twilioAuthToken", "real-twilio-auth-token");
        ReflectionTestUtils.setField(validator, "twilioVerifyServiceSid", "VA1234567890abcdef");
        ReflectionTestUtils.setField(validator, "turnstileSiteKey", "0x4AAAAAAARealProdSiteKey");
        ReflectionTestUtils.setField(validator, "turnstileSecretKey", "0x4AAAAAAARealProdSecretKey");
        ReflectionTestUtils.setField(validator, "sandboxEnabled", false);
        ReflectionTestUtils.setField(validator, "sepayWebhookApiKey", "real-sepay-prod-webhook-key-2026");

        validator.validateConfiguration();
    }

    @Test
    @DisplayName("Từ chối khởi động khi LOGIN_OTP_PROVIDER rỗng hoặc không nằm trong {dev_mode, TWILIO_VERIFY} (không fallback về dev_mode)")
    void productionConfigValidator_rejectsBlankOrInvalidOtpProviderWithoutFallback() {
        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");

        for (String invalidMode : List.of("", "   ", "MOCK_OTP", "SPEED_SMS", "TWILIO_SMS", "DEV_MODE", "ABC")) {
            ProductionConfigValidator validator = new ProductionConfigValidator(devEnv);
            ReflectionTestUtils.setField(validator, "jwtSecret", VALID_JWT);
            ReflectionTestUtils.setField(validator, "loginOtpProvider", invalidMode);

            assertThatThrownBy(validator::validateConfiguration)
                    .as("Mode '%s' must be rejected", invalidMode)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("LOGIN_OTP_PROVIDER");
        }

        ProductionConfigValidator devModeValidator = new ProductionConfigValidator(devEnv);
        ReflectionTestUtils.setField(devModeValidator, "jwtSecret", VALID_JWT);
        ReflectionTestUtils.setField(devModeValidator, "loginOtpProvider", "dev_mode");
        devModeValidator.validateConfiguration();

        ProductionConfigValidator twilioValidator = new ProductionConfigValidator(devEnv);
        ReflectionTestUtils.setField(twilioValidator, "jwtSecret", VALID_JWT);
        ReflectionTestUtils.setField(twilioValidator, "loginOtpProvider", "TWILIO_VERIFY");
        twilioValidator.validateConfiguration();
    }

    @Test
    @DisplayName("AuthService ném lỗi 500 rõ ràng khi LOGIN_OTP_PROVIDER rỗng/sai hoặc dev_mode trên prod (không fallback ngầm)")
    void authService_rejectsInvalidOrBlankOtpProviderWithoutFallbackToDevMode() {
        UserRepository userRepo = mock(UserRepository.class);
        OtpRequestRepository otpRepo = mock(OtpRequestRepository.class);
        OtpProvider devProvider = mock(OtpProvider.class);
        when(otpRepo.findTopByPhoneNumberAndPurposeOrderByCreatedAtDesc(any(), any())).thenReturn(Optional.empty());

        JwtService jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey", VALID_JWT);
        ReflectionTestUtils.setField(jwtService, "expirationMs", 86400000L);

        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        AuthService devAuth = new AuthService(
                userRepo, otpRepo, List.of(devProvider), jwtService, new BCryptPasswordEncoder(), devEnv, null, null);

        SendOtpRequest req = new SendOtpRequest();
        req.setPhoneNumber("0976137402");
        req.setDeviceFingerprint("fp-invalid-mode");

        for (String badMode : List.of("", "MOCK_OTP", "SPEED_SMS", "ABC")) {
            ReflectionTestUtils.setField(devAuth, "configuredLoginOtpProvider", badMode);
            assertThatThrownBy(() -> devAuth.sendPhoneOtp(req, "127.0.0.1"))
                    .as("AuthService must reject mode '%s'", badMode)
                    .isInstanceOf(AppException.class)
                    .satisfies(ex -> {
                        AppException appEx = (AppException) ex;
                        assertThat(appEx.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
                    });
        }
        verify(devProvider, never()).dispatchOtp(any(), any(), any());

        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        AuthService prodAuth = new AuthService(
                userRepo, otpRepo, List.of(devProvider), jwtService, new BCryptPasswordEncoder(), prodEnv, null, null);
        ReflectionTestUtils.setField(prodAuth, "configuredLoginOtpProvider", "dev_mode");

        assertThatThrownBy(() -> prodAuth.sendPhoneOtp(req, "127.0.0.1"))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo("OTP_PROVIDER_FORBIDDEN_IN_PROD");

        DevModeOtpProvider realDevProvider = new DevModeOtpProvider(prodEnv);
        assertThat(realDevProvider.getProviderCode()).isEqualTo("dev_mode");
        assertThatThrownBy(() -> realDevProvider.sendOtp("0976137402", "123456", "SMS"))
                .isInstanceOf(AppException.class);
    }

    @Test
    @DisplayName("EmailNotificationService định tuyến theo otp.login-provider và chặn prod khi thiếu SMTP")
    void emailNotificationService_routesByLoginOtpProvider() {
        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        EmailNotificationService devEmail = new EmailNotificationService(null, devEnv);
        ReflectionTestUtils.setField(devEmail, "loginOtpProvider", "dev_mode");
        devEmail.sendLoyaltyRedeemOtpEmail("customer@gmail.com", "654321", 60);

        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        EmailNotificationService prodEmail = new EmailNotificationService(null, prodEnv);
        ReflectionTestUtils.setField(prodEmail, "loginOtpProvider", "TWILIO_VERIFY");
        assertThatThrownBy(() -> prodEmail.sendLoyaltyRedeemOtpEmail("customer@gmail.com", "654321", 60))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo("SMTP_CONFIG_MISSING");
    }

    @Test
    @DisplayName("LoyaltyService hỗ trợ luồng xác minh ngoài EXT:TWILIO_VERIFY và không trả devOtpHint/devOtpCode khi dùng TWILIO_VERIFY")
    void loyaltyService_supportsExternalTwilioVerifyOtpAndRejectsInvalidMode() {
        UserRepository userRepo = mock(UserRepository.class);
        LoyaltyTierRepository tierRepo = mock(LoyaltyTierRepository.class);
        LoyaltyPointTransactionRepository txRepo = mock(LoyaltyPointTransactionRepository.class);
        OtpRequestRepository otpRepo = mock(OtpRequestRepository.class);
        OtpProvider twilioProvider = mock(OtpProvider.class);
        EmailNotificationService emailService = mock(EmailNotificationService.class);
        SystemConfigService configService = mock(SystemConfigService.class);
        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        devEnv.setProperty("app.sandbox-enabled", "true");

        when(twilioProvider.getProviderCode()).thenReturn("TWILIO_VERIFY");
        when(twilioProvider.usesExternalVerification()).thenReturn(true);
        when(configService.getInt("LOYALTY_OTP_THRESHOLD_POINTS", 50)).thenReturn(50);
        when(configService.getDecimal("LOYALTY_POINT_VALUE_VND", new BigDecimal("1000"))).thenReturn(new BigDecimal("1000"));

        User customer = User.builder()
                .id(10L)
                .phoneNumber("0976137402")
                .fullName("Khách VIP")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .loyaltyPoints(200)
                .build();
        when(userRepo.findById(10L)).thenReturn(Optional.of(customer));
        when(userRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(customer));
        when(userRepo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AtomicReference<OtpRequest> savedOtp = new AtomicReference<>();
        when(otpRepo.save(any(OtpRequest.class))).thenAnswer(inv -> {
            OtpRequest req = inv.getArgument(0);
            savedOtp.set(req);
            return req;
        });

        LoyaltyService loyaltyService = new LoyaltyService(
                userRepo, tierRepo, txRepo, otpRepo,
                List.of(twilioProvider), emailService, configService,
                new BCryptPasswordEncoder(), devEnv, new StoreScopeGuard()
        );
        ReflectionTestUtils.setField(loyaltyService, "configuredLoginOtpProvider", "TWILIO_VERIFY");
        ReflectionTestUtils.setField(loyaltyService, "otpExpiryMinutes", 5);
        ReflectionTestUtils.setField(loyaltyService, "otpMaxAttempts", 5);

        LoyaltyService.SendRedeemOtpRequest sendReq = new LoyaltyService.SendRedeemOtpRequest();
        sendReq.setPointsToRedeem(60);
        Map<String, Object> resp = loyaltyService.sendRedeemPointsOtp(customer, sendReq, "127.0.0.1");

        assertThat(resp.get("channel")).isEqualTo("SMS");
        assertThat(resp).doesNotContainKeys("devOtpHint", "devOtpCode");
        assertThat(savedOtp.get().getProvider()).isEqualTo("TWILIO_VERIFY");
        assertThat(savedOtp.get().getOtpHash()).startsWith("EXT:TWILIO_VERIFY:");

        when(otpRepo.findTopByPhoneNumberAndPurposeAndIsUsedFalseOrderByCreatedAtDesc("0976137402", OtpPurpose.REDEEM_LOYALTY_POINTS))
                .thenReturn(Optional.of(savedOtp.get()));
        when(twilioProvider.verifyExternalOtp("0976137402", "654321")).thenReturn(true);

        LoyaltyService.RedeemResult redeemRes = loyaltyService.redeemPointsForOrder(
                10L, 60, "654321", new BigDecimal("500000"));
        assertThat(redeemRes.otpVerified()).isTrue();
        assertThat(redeemRes.redeemedPoints()).isEqualTo(60);
        assertThat(savedOtp.get().getIsUsed()).isTrue();

        ReflectionTestUtils.setField(loyaltyService, "configuredLoginOtpProvider", "INVALID_MODE");
        assertThatThrownBy(() -> loyaltyService.sendRedeemPointsOtp(customer, sendReq, "127.0.0.1"))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo("INVALID_OTP_PROVIDER");
    }
}
