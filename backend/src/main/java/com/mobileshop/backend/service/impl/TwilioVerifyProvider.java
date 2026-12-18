package com.mobileshop.backend.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.service.OtpProvider;
import com.mobileshop.backend.util.PhoneNumberUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Chiến lược gửi & xác minh SMS OTP qua Twilio Verify API v2 (Free Trial / Production).
 * Tuyệt đối không ghi log Account SID đầy đủ, Auth Token, header Authorization, mã OTP hoặc phản hồi thô.
 */
@Service
@Slf4j
public class TwilioVerifyProvider implements OtpProvider {

    private static final String DEFAULT_VERIFY_API_BASE_URL = "https://verify.twilio.com";
    private static final Pattern SIX_DIGITS_PATTERN = Pattern.compile("\\b\\d{6}\\b");

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${twilio.verify.api-base-url:" + DEFAULT_VERIFY_API_BASE_URL + "}")
    private String verifyApiBaseUrl = DEFAULT_VERIFY_API_BASE_URL;

    @Value("${twilio.account-sid:}")
    private String accountSid = "";

    @Value("${twilio.auth-token:}")
    private String authToken = "";

    @Value("${twilio.verify.service-sid:}")
    private String verifyServiceSid = "";

    @Value("${twilio.verify.channel:sms}")
    private String verifyChannel = "sms";

    @Value("${twilio.verify.locale:}")
    private String verifyLocale = "";

    @Autowired
    public TwilioVerifyProvider() {
        this(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build());
    }

    TwilioVerifyProvider(HttpClient httpClient) {
        this.httpClient = httpClient;
    }

    @Override
    public String getProviderCode() {
        return "TWILIO_VERIFY";
    }

    @Override
    public boolean usesExternalVerification() {
        return true;
    }

    @Override
    public void sendOtp(String destination, String otpCode, String channel) {
        dispatchOtp(destination, otpCode, channel);
    }

    @Override
    public String dispatchOtp(String destination, String otpCode, String channel) {
        validateConfigured();

        String formattedTo = formatDestination(destination);
        String resolvedChannel = !isBlankOrPlaceholder(verifyChannel)
                ? verifyChannel.trim().toLowerCase(Locale.ROOT)
                : (!isBlankOrPlaceholder(channel) ? channel.trim().toLowerCase(Locale.ROOT) : "sms");

        StringBuilder form = new StringBuilder();
        appendFormParam(form, "To", formattedTo);
        form.append('&');
        appendFormParam(form, "Channel", resolvedChannel);
        if (!isBlankOrPlaceholder(verifyLocale)) {
            form.append('&');
            appendFormParam(form, "Locale", verifyLocale.trim());
        }

        String endpoint = trimTrailingSlash(verifyApiBaseUrl)
                + "/v2/Services/" + verifyServiceSid.trim() + "/Verifications";

        HttpResponse<String> response = executePost(endpoint, form.toString());
        JsonNode root = parseJsonSafely(response.body());
        int statusCode = response.statusCode();

        String sid = root != null ? textOrNull(root, "sid") : null;
        String status = root != null ? textOrNull(root, "status") : null;
        String twilioCode = extractTwilioErrorCode(root);
        String rawMessage = extractRawMessage(root);

        if ((statusCode == 200 || statusCode == 201)
                && sid != null && !sid.isBlank()
                && ("pending".equalsIgnoreCase(status) || "approved".equalsIgnoreCase(status))
                && (twilioCode == null || twilioCode.isBlank())) {
            log.info("[TWILIO_VERIFY] Đã tiếp nhận gửi SMS OTP (sidPrefix={}, status={})",
                    maskSid(sid), status.toLowerCase(Locale.ROOT));
            return otpCode != null ? otpCode.trim() : "";
        }

        log.warn("[TWILIO_VERIFY] Từ chối yêu cầu gửi OTP: httpStatus={}, twilioCode={}",
                statusCode, twilioCode != null ? twilioCode : "UNKNOWN");
        throw mapFailure(statusCode, twilioCode, rawMessage);
    }

    @Override
    public boolean verifyExternalOtp(String destination, String otpCode) {
        validateConfigured();

        if (otpCode == null || !otpCode.trim().matches("^[0-9]{6}$")) {
            return false;
        }

        String formattedTo = formatDestination(destination);
        StringBuilder form = new StringBuilder();
        appendFormParam(form, "To", formattedTo);
        form.append('&');
        appendFormParam(form, "Code", otpCode.trim());

        String endpoint = trimTrailingSlash(verifyApiBaseUrl)
                + "/v2/Services/" + verifyServiceSid.trim() + "/VerificationCheck";

        HttpResponse<String> response = executePost(endpoint, form.toString());
        JsonNode root = parseJsonSafely(response.body());
        int statusCode = response.statusCode();

        String sid = root != null ? textOrNull(root, "sid") : null;
        String status = root != null ? textOrNull(root, "status") : null;
        boolean valid = root != null && root.path("valid").asBoolean(false);
        String twilioCode = extractTwilioErrorCode(root);
        String rawMessage = extractRawMessage(root);

        if (statusCode == 200) {
            if ("approved".equalsIgnoreCase(status) || valid) {
                log.info("[TWILIO_VERIFY] Xác minh OTP thành công (sidPrefix={}, status=approved)", maskSid(sid));
                return true;
            }
            if ("pending".equalsIgnoreCase(status) || !valid) {
                return false;
            }
        }

        if (statusCode == 404 || "20404".equals(twilioCode)) {
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "OTP_EXPIRED",
                    "Mã OTP đã hết hạn hoặc không còn hiệu lực. Vui lòng yêu cầu mã OTP mới."
            );
        }

        if ("60202".equals(twilioCode) || statusCode == 429) {
            throw new AppException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "OTP_LOCKED",
                    "Mã OTP này đã bị khóa do nhập sai quá số lần cho phép. Vui lòng yêu cầu mã mới."
            );
        }

        log.warn("[TWILIO_VERIFY] Lỗi khi xác minh OTP: httpStatus={}, twilioCode={}",
                statusCode, twilioCode != null ? twilioCode : "UNKNOWN");
        throw mapFailure(statusCode, twilioCode, rawMessage);
    }

    String formatDestination(String destination) {
        try {
            return PhoneNumberUtils.toVietnamE164Format(destination);
        } catch (AppException ex) {
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SMS_DESTINATION",
                    "Số điện thoại nhận OTP không hợp lệ."
            );
        }
    }

    private HttpResponse<String> executePost(String endpoint, String formBody) {
        String credentials = accountSid.trim() + ":" + authToken.trim();
        String basicAuth = "Basic " + Base64.getEncoder()
                .encodeToString(credentials.getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", basicAuth)
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(formBody, StandardCharsets.UTF_8))
                .build();

        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("[TWILIO_VERIFY] Luồng gọi API bị gián đoạn: {}", ex.getMessage());
            throw new AppException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "TWILIO_NETWORK_ERROR",
                    "Không thể kết nối tới cổng xác thực Twilio Verify. Vui lòng thử lại sau."
            );
        } catch (IOException ex) {
            log.error("[TWILIO_VERIFY] Lỗi mạng khi gọi Twilio Verify ({}): {}",
                    ex.getClass().getSimpleName(), ex.getMessage());
            throw new AppException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "TWILIO_NETWORK_ERROR",
                    "Không thể kết nối tới cổng xác thực Twilio Verify. Vui lòng thử lại sau."
            );
        }
    }

    private AppException mapFailure(int httpStatus, String twilioCode, String rawMessage) {
        String code = twilioCode != null ? twilioCode.trim() : "";
        String lowerMsg = rawMessage != null ? rawMessage.toLowerCase(Locale.ROOT) : "";

        if (httpStatus == 401 || "20003".equals(code)) {
            return new AppException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "TWILIO_AUTH_FAILED",
                    "Xác thực Twilio thất bại. Vui lòng kiểm tra lại TWILIO_ACCOUNT_SID và TWILIO_AUTH_TOKEN."
            );
        }
        if ("21608".equals(code) || "572002".equals(code)
                || ("60200".equals(code) && lowerMsg.contains("verified"))) {
            return new AppException(
                    HttpStatus.BAD_REQUEST,
                    "TWILIO_UNVERIFIED_RECIPIENT",
                    "Tài khoản Twilio Free Trial chỉ gửi OTP được tới số điện thoại đã xác minh (Verified tester). Vui lòng kiểm tra số nhận trên Twilio Console."
            );
        }
        if ("21408".equals(code)) {
            return new AppException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "TWILIO_GEO_PERMISSION_DISABLED",
                    "Tài khoản Twilio chưa bật quyền gửi SMS tới Việt Nam (+84) trong Geo Permissions."
            );
        }
        if ("20404".equals(code)) {
            return new AppException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "TWILIO_VERIFY_SERVICE_NOT_FOUND",
                    "Không tìm thấy Twilio Verify Service (kiểm tra TWILIO_VERIFY_SERVICE_SID)."
            );
        }
        if ("60203".equals(code) || "60212".equals(code) || "20429".equals(code) || httpStatus == 429) {
            return new AppException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "TWILIO_RATE_LIMITED",
                    "Twilio Verify đang giới hạn tốc độ gửi hoặc kiểm tra OTP. Vui lòng chờ giây lát và thử lại."
            );
        }

        String sanitized = sanitizeGatewayMessage(rawMessage);
        String detail = sanitized.isEmpty()
                ? "Cổng Twilio Verify từ chối yêu cầu (HTTP " + httpStatus + ")."
                : "Cổng Twilio Verify từ chối yêu cầu"
                  + (!code.isEmpty() ? " (mã " + code + ")" : "")
                  + ": " + sanitized;

        return new AppException(HttpStatus.BAD_GATEWAY, "TWILIO_GATEWAY_ERROR", detail);
    }

    private void validateConfigured() {
        if (isBlankOrPlaceholder(accountSid)
                || isBlankOrPlaceholder(authToken)
                || isBlankOrPlaceholder(verifyServiceSid)) {
            throw new AppException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "TWILIO_VERIFY_NOT_CONFIGURED",
                    "Chưa cấu hình đầy đủ TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN và TWILIO_VERIFY_SERVICE_SID cho Twilio Verify."
            );
        }
    }

    private JsonNode parseJsonSafely(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(body);
        } catch (IOException ex) {
            return null;
        }
    }

    private static String extractTwilioErrorCode(JsonNode root) {
        if (root == null) {
            return null;
        }
        JsonNode errNode = root.get("error_code");
        if (errNode != null && !errNode.isNull()) {
            String text = errNode.asText("").trim();
            if (!text.isEmpty() && !"null".equalsIgnoreCase(text)) {
                return text;
            }
        }
        JsonNode codeNode = root.get("code");
        if (codeNode != null && !codeNode.isNull()) {
            String text = codeNode.asText("").trim();
            if (!text.isEmpty() && !"null".equalsIgnoreCase(text)) {
                return text;
            }
        }
        return null;
    }

    private static String extractRawMessage(JsonNode root) {
        if (root == null) {
            return null;
        }
        String msg = textOrNull(root, "message");
        return msg != null ? msg : textOrNull(root, "error_message");
    }

    private static String textOrNull(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        String text = node.asText("").trim();
        return text.isEmpty() ? null : text;
    }

    private static void appendFormParam(StringBuilder sb, String key, String value) {
        sb.append(URLEncoder.encode(key, StandardCharsets.UTF_8));
        sb.append('=');
        sb.append(URLEncoder.encode(value, StandardCharsets.UTF_8));
    }

    private static String maskSid(String sid) {
        if (sid == null || sid.isBlank()) {
            return "***";
        }
        String trimmed = sid.trim();
        return trimmed.length() <= 6 ? trimmed : trimmed.substring(0, 6) + "***";
    }

    private static String sanitizeGatewayMessage(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String cleaned = SIX_DIGITS_PATTERN.matcher(raw.trim()).replaceAll("******");
        return cleaned.length() > 180 ? cleaned.substring(0, 180) + "..." : cleaned;
    }

    private static String trimTrailingSlash(String url) {
        if (url == null || url.isBlank()) {
            return DEFAULT_VERIFY_API_BASE_URL;
        }
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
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
