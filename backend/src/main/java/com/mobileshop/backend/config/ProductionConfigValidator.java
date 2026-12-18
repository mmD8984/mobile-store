package com.mobileshop.backend.config;

import com.mobileshop.backend.util.OtpProviderUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Mục 2.2: Kiểm tra cấu hình bảo mật bắt buộc ngay khi khởi động ứng dụng.
 * - Tuyệt đối chặn khởi động môi trường Production (prod) nếu thiếu secret bắt buộc,
 *   sử dụng placeholder, khóa thử nghiệm Cloudflare Turnstile hoặc bật chế độ Sandbox.
 */
@Component
@Slf4j
public class ProductionConfigValidator implements InitializingBean {

    private static final Set<String> KNOWN_TEST_TURNSTILE_KEYS = Set.of(
            "1x00000000000000000000BB",
            "2x00000000000000000000BB",
            "1x00000000000000000000AA",
            "2x00000000000000000000AB",
            "3x00000000000000000000FF",
            "1x0000000000000000000000000000000AA",
            "2x0000000000000000000000000000000AA",
            "3x0000000000000000000000000000000AA"
    );

    private static final Set<String> FORBIDDEN_JWT_SECRETS_ON_PROD = Set.of(
            "MobileStoreOmnichannelO2OSuperSecretKeyForJwtHs256Algorithm2026!",
            "TestProfileOnlyEphemeralJwtSigningKeyMinimum32BytesLong2026!"
    );

    private static final Set<String> FORBIDDEN_SEPAY_KEYS_ON_PROD = Set.of(
            "dev-only-local-sepay-webhook-key-2026",
            "test-only-sepay-webhook-api-key-2026"
    );

    private final Environment environment;

    @Value("${spring.datasource.password:}")
    private String dbPassword;

    @Value("${jwt.secret:}")
    private String jwtSecret;

    @Value("${otp.login-provider:}")
    private String loginOtpProvider;

    @Value("${twilio.account-sid:}")
    private String twilioAccountSid;

    @Value("${twilio.auth-token:}")
    private String twilioAuthToken;

    @Value("${twilio.verify.service-sid:}")
    private String twilioVerifyServiceSid;

    @Value("${turnstile.enabled:true}")
    private boolean turnstileEnabled;

    @Value("${turnstile.site-key:}")
    private String turnstileSiteKey;

    @Value("${turnstile.secret-key:}")
    private String turnstileSecretKey;

    @Value("${app.sandbox-enabled:false}")
    private boolean sandboxEnabled;

    @Value("${sepay.webhook-api-key:}")
    private String sepayWebhookApiKey;

    public ProductionConfigValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        validateConfiguration();
    }

    public void validateConfiguration() {
        boolean isProd = OtpProviderUtils.isProdProfile(environment);
        List<String> errors = new ArrayList<>();

        if (isBlankOrPlaceholder(jwtSecret)) {
            errors.add("Thiếu biến môi trường bắt buộc JWT_SECRET (tối thiểu 32 ký tự). Hãy sao chép .env.example thành .env và cấu hình JWT_SECRET.");
        } else if (jwtSecret.trim().getBytes(StandardCharsets.UTF_8).length < 32) {
            errors.add("JWT_SECRET quá ngắn: thuật toán HMAC-SHA256 yêu cầu độ dài tối thiểu 32 bytes.");
        }

        String trimmedOtpProvider = loginOtpProvider != null ? loginOtpProvider.trim() : "";
        if (trimmedOtpProvider.isEmpty()) {
            errors.add("Thiếu biến môi trường bắt buộc LOGIN_OTP_PROVIDER (otp.login-provider). Chỉ chấp nhận chính xác: dev_mode hoặc TWILIO_VERIFY.");
        } else if (!OtpProviderUtils.MODE_DEV.equals(trimmedOtpProvider)
                && !OtpProviderUtils.MODE_TWILIO_VERIFY.equals(trimmedOtpProvider)) {
            errors.add("Giá trị LOGIN_OTP_PROVIDER (otp.login-provider) không hợp lệ: '" + trimmedOtpProvider
                    + "'. Chỉ chấp nhận chính xác: dev_mode hoặc TWILIO_VERIFY.");
        }

        if (isProd) {
            if (isBlankOrPlaceholder(dbPassword)) {
                errors.add("Môi trường Production bắt buộc cấu hình mật khẩu cơ sở dữ liệu (DB_PASSWORD).");
            }
            if (jwtSecret != null && FORBIDDEN_JWT_SECRETS_ON_PROD.contains(jwtSecret.trim())) {
                errors.add("Môi trường Production không được sử dụng khóa JWT_SECRET mặc định của môi trường phát triển/kiểm thử.");
            }
            if (sandboxEnabled) {
                errors.add("Môi trường Production không cho phép bật chế độ giả lập Sandbox (APP_SANDBOX_ENABLED phải là false).");
            }
            if (OtpProviderUtils.MODE_DEV.equals(trimmedOtpProvider)) {
                errors.add("Môi trường Production không cho phép sử dụng LOGIN_OTP_PROVIDER=dev_mode; bắt buộc dùng TWILIO_VERIFY.");
            }
            if (isBlankOrPlaceholder(twilioAccountSid)
                    || isBlankOrPlaceholder(twilioAuthToken)
                    || isBlankOrPlaceholder(twilioVerifyServiceSid)) {
                errors.add("Môi trường Production bắt buộc cấu hình đầy đủ TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN và TWILIO_VERIFY_SERVICE_SID cho TWILIO_VERIFY.");
            }
            if (!turnstileEnabled) {
                errors.add("Môi trường Production bắt buộc bật xác minh chống spam Cloudflare Turnstile (TURNSTILE_ENABLED=true).");
            }
            if (isBlankOrPlaceholder(turnstileSiteKey) || KNOWN_TEST_TURNSTILE_KEYS.contains(turnstileSiteKey.trim())) {
                errors.add("Môi trường Production bắt buộc cấu hình TURNSTILE_SITE_KEY thật (loại Invisible), không được dùng khóa thử nghiệm.");
            }
            if (isBlankOrPlaceholder(turnstileSecretKey) || KNOWN_TEST_TURNSTILE_KEYS.contains(turnstileSecretKey.trim())) {
                errors.add("Môi trường Production bắt buộc cấu hình TURNSTILE_SECRET_KEY thật, không được dùng khóa thử nghiệm.");
            }
            if (isBlankOrPlaceholder(sepayWebhookApiKey) || FORBIDDEN_SEPAY_KEYS_ON_PROD.contains(sepayWebhookApiKey.trim())) {
                errors.add("Môi trường Production bắt buộc cấu hình SEPAY_WEBHOOK_API_KEY thật, không được dùng khóa thử nghiệm.");
            }
        }

        if (!errors.isEmpty()) {
            String message = "Lỗi cấu hình bảo mật hệ thống:\n - " + String.join("\n - ", errors);
            log.error(message);
            throw new IllegalStateException(message);
        }
    }

    private static boolean isBlankOrPlaceholder(String value) {
        if (value == null) {
            return true;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty()
                || (trimmed.startsWith("<") && trimmed.endsWith(">"))
                || trimmed.startsWith("YOUR_");
    }
}
