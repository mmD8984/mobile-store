package com.mobileshop.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.exception.AppException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;

/**
 * CN 44: Xác thực Cloudflare Turnstile chống bot spam SMS OTP (Chế độ Invisible).
 */
@Service
@Slf4j
public class TurnstileService {

    private static final String CLOUDFLARE_VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";
    private static final String CF_TEST_SECRET_PASS = "1x0000000000000000000000000000000AA";
    private static final String CF_TEST_INVISIBLE_SITE_KEY = "1x00000000000000000000BB";

    private static final Set<String> CF_KNOWN_TEST_SITE_KEYS = Set.of(
            "1x00000000000000000000BB", // Invisible - Always passes
            "2x00000000000000000000BB", // Invisible - Always blocks
            "1x00000000000000000000AA", // Visible - Always passes (legacy)
            "2x00000000000000000000AB", // Visible - Always blocks (legacy)
            "3x00000000000000000000FF"  // Visible - Forces interactive challenge
    );

    private static final Set<String> CF_KNOWN_TEST_SECRET_KEYS = Set.of(
            "1x0000000000000000000000000000000AA",
            "2x0000000000000000000000000000000AA",
            "3x0000000000000000000000000000000AA"
    );

    private final Environment environment;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Value("${turnstile.enabled:true}")
    private boolean enabled;

    @Value("${turnstile.site-key:1x00000000000000000000BB}")
    private String siteKey;

    @Value("${turnstile.secret-key:1x0000000000000000000000000000000AA}")
    private String secretKey;

    @Value("${turnstile.widget-mode:invisible}")
    private String widgetMode;

    public TurnstileService(Environment environment) {
        this.environment = environment;
    }

    private boolean isProdProfile() {
        return Arrays.asList(environment.getActiveProfiles()).contains("prod");
    }

    private static boolean isDummySiteKey(String key) {
        return key != null && CF_KNOWN_TEST_SITE_KEYS.contains(key.trim());
    }

    private static boolean isDummySecretKey(String key) {
        return key != null && CF_KNOWN_TEST_SECRET_KEYS.contains(key.trim());
    }

    public Map<String, Object> getClientConfig() {
        boolean isProd = isProdProfile();
        String trimmedSiteKey = siteKey != null ? siteKey.trim() : "";

        // Ở môi trường DEV, nếu còn khóa thử nghiệm Visible cũ thì chuẩn hóa sang khóa thử nghiệm Invisible
        if (!isProd && "1x00000000000000000000AA".equals(trimmedSiteKey)) {
            trimmedSiteKey = CF_TEST_INVISIBLE_SITE_KEY;
        }

        boolean usingTestKey = isDummySiteKey(trimmedSiteKey);
        if (isProd && usingTestKey) {
            trimmedSiteKey = "";
            usingTestKey = false;
        }

        return Map.of(
                "enabled", enabled,
                "siteKey", trimmedSiteKey,
                "usingTestKey", usingTestKey,
                "widgetMode", widgetMode != null && !widgetMode.isBlank() ? widgetMode.trim() : "invisible"
        );
    }

    public boolean verifyTurnstileToken(String token, String remoteIp) {
        if (!enabled) {
            return true;
        }

        boolean isProd = isProdProfile();
        String cleanToken = token != null ? token.trim() : "";

        // Phục vụ kiểm thử trường hợp thất bại rõ ràng
        if ("INVALID_TURNSTILE_TOKEN".equalsIgnoreCase(cleanToken)
                || "FAIL".equalsIgnoreCase(cleanToken)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "TURNSTILE_VERIFICATION_FAILED",
                    "Xác thực chống spam Cloudflare Turnstile không hợp lệ. Vui lòng thử lại.");
        }

        if (isProd) {
            if (secretKey == null || secretKey.isBlank() || isDummySecretKey(secretKey)
                    || siteKey == null || siteKey.isBlank() || isDummySiteKey(siteKey)) {
                throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "TURNSTILE_PROD_KEY_MISSING",
                        "Môi trường Production bắt buộc cấu hình TURNSTILE_SITE_KEY và TURNSTILE_SECRET_KEY thật (loại Invisible).");
            }
            if (cleanToken.isEmpty()) {
                throw new AppException(HttpStatus.BAD_REQUEST, "TURNSTILE_TOKEN_REQUIRED",
                        "Thiếu mã xác thực chống spam Cloudflare Turnstile.");
            }
        } else {
            // Ở chế độ DEV: nếu client không gửi token (VD: gọi thử trực tiếp từ Swagger), ghi nhận chưa xác minh Turnstile
            if (cleanToken.isEmpty()) {
                return false;
            }
        }

        try {
            StringBuilder form = new StringBuilder();
            form.append("secret=").append(URLEncoder.encode(secretKey.trim(), StandardCharsets.UTF_8));
            form.append("&response=").append(URLEncoder.encode(cleanToken, StandardCharsets.UTF_8));
            if (remoteIp != null && !remoteIp.isBlank()) {
                form.append("&remoteip=").append(URLEncoder.encode(remoteIp.trim(), StandardCharsets.UTF_8));
            }

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(CLOUDFLARE_VERIFY_URL))
                    .timeout(Duration.ofSeconds(6))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form.toString(), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            JsonNode json = objectMapper.readTree(res.body());
            boolean success = json.path("success").asBoolean(false);
            if (!success) {
                throw new AppException(HttpStatus.BAD_REQUEST, "TURNSTILE_VERIFICATION_FAILED",
                        "Xác thực chống spam Cloudflare Turnstile thất bại hoặc đã hết hạn.");
            }
            return true;
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            if (!isProd && CF_TEST_SECRET_PASS.equals(secretKey != null ? secretKey.trim() : "")) {
                log.warn("[CN 44 Turnstile DEV] Không kết nối được Cloudflare API ({}), chấp nhận token DEV test.", e.getMessage());
                return true;
            }
            log.error("[CN 44 Turnstile] Lỗi gọi API Cloudflare Turnstile: {}", e.getMessage());
            throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "TURNSTILE_UNAVAILABLE",
                    "Không thể xác minh chống spam lúc này. Vui lòng thử lại sau giây lát.");
        }
    }
}
