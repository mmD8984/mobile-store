package com.mobileshop.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.config.ProductionConfigValidator;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.service.impl.SpeedSmsProvider;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpeedSmsAndProdSecurityConfigTests {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("Mục 2.3 & CN01: SpeedSmsProvider gửi đúng chuẩn HTTP Basic Auth + JSON Payload SpeedSMS API")
    void speedSmsProvider_sendsValidRequestAndParsesSuccess() throws Exception {
        AtomicReference<String> authHeaderRef = new AtomicReference<>();
        AtomicReference<String> bodyRef = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/index.php/sms/send", exchange -> {
            authHeaderRef.set(exchange.getRequestHeaders().getFirst("Authorization"));
            bodyRef.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"status\":\"success\",\"code\":\"00\",\"data\":{\"tranId\":987654,\"totalSMS\":1}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();

        try {
            String url = "http://localhost:" + server.getAddress().getPort() + "/index.php/sms/send";
            SpeedSmsProvider provider = new SpeedSmsProvider(url, "test-speedsms-api-token", 2, "MOBILESTORE");
            provider.sendOtp("0912345678", "482910", "SMS");

            String expectedAuth = "Basic " + Base64.getEncoder()
                    .encodeToString("test-speedsms-api-token:x".getBytes(StandardCharsets.UTF_8));
            assertThat(authHeaderRef.get()).isEqualTo(expectedAuth);

            JsonNode payload = objectMapper.readTree(bodyRef.get());
            assertThat(payload.path("to").get(0).asText()).isEqualTo("84912345678");
            assertThat(payload.path("sms_type").asInt()).isEqualTo(2);
            assertThat(payload.path("sender").asText()).isEqualTo("MOBILESTORE");
            assertThat(payload.path("content").asText()).contains("482910");
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Mục 2.3 & CN01: SpeedSmsProvider báo lỗi rõ ràng khi thiếu SPEEDSMS_ACCESS_TOKEN hoặc cổng trả lỗi")
    void speedSmsProvider_handlesMissingTokenAndGatewayError() throws Exception {
        SpeedSmsProvider unconfigured = new SpeedSmsProvider(
                "https://api.speedsms.vn/index.php/sms/send", "", 2, "");
        assertThatThrownBy(() -> unconfigured.sendOtp("0912345678", "123456", "SMS"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(appEx.getCode()).isEqualTo("SPEEDSMS_CONFIG_MISSING");
                });

        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/sms", exchange -> {
            byte[] resp = "{\"status\":\"error\",\"code\":\"105\",\"message\":\"Invalid brandname\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();
        try {
            String url = "http://localhost:" + server.getAddress().getPort() + "/sms";
            SpeedSmsProvider provider = new SpeedSmsProvider(url, "valid-token", 3, "BAD_BRAND");
            assertThatThrownBy(() -> provider.sendOtp("0912345678", "123456", "SMS"))
                    .isInstanceOf(AppException.class)
                    .satisfies(ex -> assertThat(((AppException) ex).getCode()).isEqualTo("SPEEDSMS_REJECTED"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Mục 2.2: ProductionConfigValidator chặn khởi động môi trường prod khi thiếu secret hoặc dùng khóa test")
    void productionConfigValidator_rejectsMissingOrDummySecretsOnProd() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");

        ProductionConfigValidator validator = new ProductionConfigValidator(prodEnv);
        ReflectionTestUtils.setField(validator, "dbPassword", "");
        ReflectionTestUtils.setField(validator, "jwtSecret", "<YOUR_JWT_SECRET>");
        ReflectionTestUtils.setField(validator, "otpProvider", "MOCK_OTP");
        ReflectionTestUtils.setField(validator, "speedSmsAccessToken", "");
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
                .hasMessageContaining("SPEED_SMS")
                .hasMessageContaining("SPEEDSMS_ACCESS_TOKEN")
                .hasMessageContaining("TURNSTILE_SITE_KEY")
                .hasMessageContaining("TURNSTILE_SECRET_KEY")
                .hasMessageContaining("SEPAY_WEBHOOK_API_KEY");

        // Khi nạp đầy đủ cấu hình Production hợp lệ -> khởi động thành công
        ReflectionTestUtils.setField(validator, "dbPassword", "StrongProdDbPass#2026");
        ReflectionTestUtils.setField(validator, "jwtSecret", "ProdRandomHs256SigningKeyWithMoreThan32BytesLength2026!!");
        ReflectionTestUtils.setField(validator, "otpProvider", "SPEED_SMS");
        ReflectionTestUtils.setField(validator, "speedSmsAccessToken", "real-speedsms-prod-token");
        ReflectionTestUtils.setField(validator, "turnstileSiteKey", "0x4AAAAAAARealProdSiteKey");
        ReflectionTestUtils.setField(validator, "turnstileSecretKey", "0x4AAAAAAARealProdSecretKey");
        ReflectionTestUtils.setField(validator, "sandboxEnabled", false);
        ReflectionTestUtils.setField(validator, "sepayWebhookApiKey", "real-sepay-prod-webhook-key-2026");

        validator.validateConfiguration();
    }
}
