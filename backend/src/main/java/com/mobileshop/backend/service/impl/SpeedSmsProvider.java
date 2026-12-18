package com.mobileshop.backend.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.service.OtpProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Chiến lược gửi OTP thật qua cổng SpeedSMS REST API chính thức (CN 01 Bước 4 & Mục 2.3).
 * Tài liệu API chính thức SpeedSMS:
 *   - Endpoint: POST https://api.speedsms.vn/index.php/sms/send
 *   - Xác thực: HTTP Basic Auth với username = API Access Token, password = "x"
 *   - Payload JSON: { "to": ["849xxxxxxxx"], "content": "...", "sms_type": 2, "sender": "..." }
 *   - Phản hồi JSON: { "status": "success", "code": "00", "data": { "tranId": ... } }
 * Tuyệt đối không ghi log mã OTP hoặc API Access Token.
 */
@Service
@Slf4j
public class SpeedSmsProvider implements OtpProvider {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient;

    @Value("${speedsms.api-url:https://api.speedsms.vn/index.php/sms/send}")
    private String apiUrl;

    @Value("${speedsms.access-token:}")
    private String accessToken;

    @Value("${speedsms.sms-type:2}")
    private int smsType;

    @Value("${speedsms.sender:}")
    private String sender;

    @Autowired
    public SpeedSmsProvider() {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build());
    }

    public SpeedSmsProvider(
            String apiUrl,
            String accessToken,
            int smsType,
            String sender
    ) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build());
        this.apiUrl = apiUrl;
        this.accessToken = accessToken;
        this.smsType = smsType;
        this.sender = sender;
    }

    private SpeedSmsProvider(HttpClient httpClient) {
        this.httpClient = httpClient;
    }

    @Override
    public String getProviderCode() {
        return "SPEED_SMS";
    }

    @Override
    public void sendOtp(String destination, String otpCode, String channel) {
        if (accessToken == null || accessToken.isBlank()
                || accessToken.trim().startsWith("<")
                || accessToken.trim().startsWith("YOUR_")) {
            throw new AppException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "SPEEDSMS_CONFIG_MISSING",
                    "Dịch vụ gửi tin nhắn SMS OTP hiện chưa được cấu hình khóa kết nối (SPEEDSMS_ACCESS_TOKEN)."
            );
        }
        if (destination == null || destination.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_SMS_DESTINATION",
                    "Số điện thoại nhận OTP không hợp lệ.");
        }

        String normalizedRecipient = normalizeVietnamesePhoneForSpeedSms(destination.trim());
        String content = String.format(
                "MobileStore: Ma xac thuc OTP cua ban la %s. Ma co hieu luc trong 5 phut. Tuyet doi khong chia se ma nay.",
                otpCode
        );

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("to", List.of(normalizedRecipient));
        payload.put("content", content);
        payload.put("sms_type", smsType > 0 ? smsType : 2);
        if (sender != null && !sender.isBlank() && !sender.trim().startsWith("<")) {
            payload.put("sender", sender.trim());
        }

        String basicCredentials = accessToken.trim() + ":x";
        String basicAuthHeader = "Basic " + Base64.getEncoder()
                .encodeToString(basicCredentials.getBytes(StandardCharsets.UTF_8));

        try {
            String requestBody = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl.trim()))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", basicAuthHeader)
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int statusCode = response.statusCode();

            if (statusCode < 200 || statusCode >= 300) {
                log.error("[SPEED_SMS] Cổng SpeedSMS phản hồi HTTP {} cho thuê bao {}",
                        statusCode, maskPhone(normalizedRecipient));
                throw new AppException(
                        HttpStatus.BAD_GATEWAY,
                        "SPEEDSMS_HTTP_ERROR",
                        "Không thể gửi tin nhắn SMS OTP lúc này. Vui lòng thử lại sau giây lát."
                );
            }

            JsonNode root = objectMapper.readTree(response.body());
            String status = root.path("status").asText("");
            if (!"success".equalsIgnoreCase(status)) {
                String errorCode = root.path("code").asText("UNKNOWN");
                String errorMsg = root.path("message").asText("Lỗi từ cổng SMS");
                log.error("[SPEED_SMS] Gửi SMS thất bại tới {} (code={}, message={})",
                        maskPhone(normalizedRecipient), errorCode, errorMsg);
                throw new AppException(
                        HttpStatus.BAD_GATEWAY,
                        "SPEEDSMS_REJECTED",
                        "Cổng tin nhắn từ chối gửi OTP (mã lỗi: " + errorCode + "). Vui lòng kiểm tra lại số điện thoại hoặc cấu hình Brandname."
                );
            }

            long tranId = root.path("data").path("tranId").asLong(0L);
            log.info("[SPEED_SMS] Đã gửi SMS OTP thành công tới {} (tranId={})",
                    maskPhone(normalizedRecipient), tranId);
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            log.error("[SPEED_SMS] Lỗi kết nối tới SpeedSMS API cho thuê bao {}: {}",
                    maskPhone(normalizedRecipient), e.getClass().getSimpleName());
            throw new AppException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "SPEEDSMS_UNAVAILABLE",
                    "Không thể kết nối dịch vụ SMS OTP lúc này. Vui lòng thử lại sau."
            );
        }
    }

    static String normalizeVietnamesePhoneForSpeedSms(String rawPhone) {
        String digits = rawPhone.replaceAll("[\\s\\-\\.()]", "");
        if (digits.startsWith("+84")) {
            return "84" + digits.substring(3);
        }
        if (digits.startsWith("0") && digits.length() >= 10) {
            return "84" + digits.substring(1);
        }
        return digits;
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 6) {
            return "***";
        }
        return phone.substring(0, 4) + "****" + phone.substring(phone.length() - 2);
    }
}
