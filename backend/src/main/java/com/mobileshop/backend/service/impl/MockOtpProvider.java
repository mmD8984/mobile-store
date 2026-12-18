package com.mobileshop.backend.service.impl;

import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.service.OtpProvider;
import lombok.RequiredArgsConstructor;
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

/**
 * Chiến lược gửi OTP dùng cho môi trường DEV (CN 01 Bước 4):
 * 1. In mã OTP ra Console của IntelliJ IDEA.
 * 2. Bắn thông báo mã OTP thời gian thực về điện thoại qua Telegram Bot (miễn phí 100%).
 * Chặn tuyệt đối không cho phép chạy trên môi trường Production.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MockOtpProvider implements OtpProvider {

    private final Environment environment;

    @Value("${telegram.bot.token:}")
    private String telegramBotToken;

    @Value("${telegram.chat.id:}")
    private String telegramChatId;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Override
    public String getProviderCode() {
        return "MOCK_OTP";
    }

    @Override
    public void sendOtp(String destination, String otpCode, String channel) {
        // Quy tắc CN 01 Bước 4: Chặn tuyệt đối chế độ mock trên Production
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (isProd) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Lỗi bảo mật: Không được phép sử dụng MockOTPProvider trên môi trường Production!");
        }

        // 1. In ra Console của IntelliJ IDEA
        log.info("==================================================");
        log.info(" [MOCK OTP PROVIDER - DEV MODE]");
        log.info(" Kênh gửi   : {}", channel);
        log.info(" Người nhận : {}", destination);
        log.info(" MÃ OTP 6 SỐ: {} (Hiệu lực 5 phút)", otpCode);
        log.info("==================================================");

        // 2. Gửi thông báo về điện thoại qua Telegram Bot
        if (telegramBotToken != null && !telegramBotToken.isBlank()
                && telegramChatId != null && !telegramChatId.isBlank()) {
            sendToTelegram(destination, otpCode, channel);
        }
    }

    private void sendToTelegram(String destination, String otpCode, String channel) {
        try {
            String message = String.format(
                    "📱 [MobileStore - Mã xác thực]\n" +
                    "• Kênh xác thực: %s\n" +
                    "• Tài khoản nhận: %s\n" +
                    "• Mã OTP 6 số của bạn là: %s\n" +
                    "• Thời hạn hiệu lực: 5 phút (Không chia sẻ mã này cho bất kỳ ai)",
                    channel, destination, otpCode
            );

            String formBody = "chat_id=" + URLEncoder.encode(telegramChatId.trim(), StandardCharsets.UTF_8)
                    + "&text=" + URLEncoder.encode(message, StandardCharsets.UTF_8);

            String url = "https://api.telegram.org/bot" + telegramBotToken.trim() + "/sendMessage";

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(formBody, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 200) {
                log.info("[TELEGRAM OTP] Đã gửi mã OTP của {} về Telegram (Chat ID: {}) thành công!",
                        destination, telegramChatId);
            } else {
                log.warn("[TELEGRAM OTP] Gửi Telegram thất bại (HTTP {}): {}",
                        response.statusCode(), response.body());
            }
        } catch (Exception e) {
            log.warn("[TELEGRAM OTP] Không thể kết nối Telegram API ({}), vui lòng xem mã OTP trên Console.",
                    e.getMessage());
        }
    }
}
