package com.mobileshop.backend.service.impl;

import com.mobileshop.backend.dto.request.SendOtpRequest;
import com.mobileshop.backend.dto.request.VerifyOtpRequest;
import com.mobileshop.backend.dto.response.AuthResponse;
import com.mobileshop.backend.entity.OtpPurpose;
import com.mobileshop.backend.entity.OtpRequest;
import com.mobileshop.backend.entity.Role;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.entity.UserStatus;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.OtpRequestRepository;
import com.mobileshop.backend.repository.UserRepository;
import com.mobileshop.backend.service.AuthService;
import com.mobileshop.backend.service.JwtService;
import com.mobileshop.backend.service.OtpProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TwilioVerifyProviderTests {

    @Mock
    private HttpClient mockHttpClient;

    @Mock
    private HttpResponse<String> mockResponse;

    private TwilioVerifyProvider provider;

    @BeforeEach
    void setUp() {
        provider = new TwilioVerifyProvider(mockHttpClient);
        ReflectionTestUtils.setField(provider, "verifyApiBaseUrl", "https://verify.twilio.com");
        ReflectionTestUtils.setField(provider, "accountSid", "AC_TEST_123");
        ReflectionTestUtils.setField(provider, "authToken", "tok_test_secret");
        ReflectionTestUtils.setField(provider, "verifyServiceSid", "VA_TEST_999");
        ReflectionTestUtils.setField(provider, "verifyChannel", "sms");
        ReflectionTestUtils.setField(provider, "verifyLocale", "");
    }

    private static String extractRequestBody(HttpRequest request) {
        StringBuilder sb = new StringBuilder();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer item) {
                sb.append(StandardCharsets.UTF_8.decode(item));
            }

            @Override
            public void onError(Throwable throwable) {
                throw new RuntimeException(throwable);
            }

            @Override
            public void onComplete() {
            }
        });
        return sb.toString();
    }

    @Test
    @DisplayName("1. Gửi OTP qua Twilio Verify thành công (HTTP 201, status=pending, To=+84976137402, Channel=sms)")
    @SuppressWarnings("unchecked")
    void dispatchOtp_success_sendsExpectedVerifyRequest() throws Exception {
        when(mockResponse.statusCode()).thenReturn(201);
        when(mockResponse.body()).thenReturn("{\"sid\":\"VE1234567890\",\"status\":\"pending\"}");
        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(mockResponse);

        String result = provider.dispatchOtp("0976137402", "123456", "SMS");
        assertEquals("123456", result);
        assertTrue(provider.usesExternalVerification());

        ArgumentCaptor<HttpRequest> reqCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(mockHttpClient).send(reqCaptor.capture(), any(HttpResponse.BodyHandler.class));
        HttpRequest req = reqCaptor.getValue();

        assertEquals("https://verify.twilio.com/v2/Services/VA_TEST_999/Verifications", req.uri().toString());
        String expectedAuth = "Basic " + Base64.getEncoder()
                .encodeToString("AC_TEST_123:tok_test_secret".getBytes(StandardCharsets.UTF_8));
        assertEquals(expectedAuth, req.headers().firstValue("Authorization").orElse(""));

        String body = extractRequestBody(req);
        assertTrue(body.contains("To=%2B84976137402"));
        assertTrue(body.contains("Channel=sms"));
        assertFalse(body.contains("Locale="));
    }

    @Test
    @DisplayName("2. formatDestination chuẩn hóa số Việt Nam dạng 09.../84.../+84... sang chuẩn E.164 (+84976137402)")
    @SuppressWarnings("unchecked")
    void formatAndSend_normalizesVietnamPhoneToE164() throws Exception {
        when(mockResponse.statusCode()).thenReturn(201);
        when(mockResponse.body()).thenReturn("{\"sid\":\"VE_E164_1\",\"status\":\"pending\"}");
        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(mockResponse);

        provider.dispatchOtp("84976137402", "654321", "SMS");

        ArgumentCaptor<HttpRequest> reqCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(mockHttpClient).send(reqCaptor.capture(), any(HttpResponse.BodyHandler.class));
        assertTrue(extractRequestBody(reqCaptor.getValue()).contains("To=%2B84976137402"));
    }

    @Test
    @DisplayName("3. verifyExternalOtp trả về true khi approved và false khi pending/sai mã")
    @SuppressWarnings("unchecked")
    void verifyExternalOtp_approvedAndPending() throws Exception {
        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(mockResponse);

        when(mockResponse.statusCode()).thenReturn(200);
        when(mockResponse.body()).thenReturn("{\"sid\":\"VE_CHK_1\",\"status\":\"approved\",\"valid\":true}");
        assertTrue(provider.verifyExternalOtp("0976137402", "789012"));

        ArgumentCaptor<HttpRequest> reqCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(mockHttpClient, atLeastOnce()).send(reqCaptor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("https://verify.twilio.com/v2/Services/VA_TEST_999/VerificationCheck",
                reqCaptor.getValue().uri().toString());
        assertTrue(extractRequestBody(reqCaptor.getValue()).contains("Code=789012"));

        when(mockResponse.statusCode()).thenReturn(200);
        when(mockResponse.body()).thenReturn("{\"sid\":\"VE_CHK_2\",\"status\":\"pending\",\"valid\":false}");
        assertFalse(provider.verifyExternalOtp("0976137402", "000000"));
    }

    @Test
    @DisplayName("4. Ánh xạ lỗi VerificationCheck 404/20404 -> OTP_EXPIRED, 429/60202 -> OTP_LOCKED, 572002 -> TWILIO_UNVERIFIED_RECIPIENT")
    @SuppressWarnings("unchecked")
    void verifyAndDispatch_errorMapping() throws Exception {
        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(mockResponse);

        when(mockResponse.statusCode()).thenReturn(404);
        when(mockResponse.body()).thenReturn("{\"code\":20404,\"message\":\"The requested resource was not found\"}");
        AppException expiredEx = assertThrows(AppException.class,
                () -> provider.verifyExternalOtp("0976137402", "123456"));
        assertEquals(HttpStatus.BAD_REQUEST, expiredEx.getStatus());
        assertEquals("OTP_EXPIRED", expiredEx.getCode());

        when(mockResponse.statusCode()).thenReturn(429);
        when(mockResponse.body()).thenReturn("{\"code\":60202,\"message\":\"Max check attempts reached\"}");
        AppException lockedEx = assertThrows(AppException.class,
                () -> provider.verifyExternalOtp("0976137402", "123456"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, lockedEx.getStatus());
        assertEquals("OTP_LOCKED", lockedEx.getCode());

        when(mockResponse.statusCode()).thenReturn(400);
        when(mockResponse.body()).thenReturn("{\"code\":572002,\"message\":\"Please add verified recipient\"}");
        AppException unverifiedEx = assertThrows(AppException.class,
                () -> provider.dispatchOtp("0976137402", "123456", "SMS"));
        assertEquals(HttpStatus.BAD_REQUEST, unverifiedEx.getStatus());
        assertEquals("TWILIO_UNVERIFIED_RECIPIENT", unverifiedEx.getCode());
    }

    @Test
    @DisplayName("5. Thiếu cấu hình Twilio Verify trả về 503 TWILIO_VERIFY_NOT_CONFIGURED")
    void missingConfig_throws503() {
        ReflectionTestUtils.setField(provider, "verifyServiceSid", "");
        AppException dispatchEx = assertThrows(AppException.class,
                () -> provider.dispatchOtp("0976137402", "123456", "SMS"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, dispatchEx.getStatus());
        assertEquals("TWILIO_VERIFY_NOT_CONFIGURED", dispatchEx.getCode());

        AppException verifyEx = assertThrows(AppException.class,
                () -> provider.verifyExternalOtp("0976137402", "123456"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, verifyEx.getStatus());
        assertEquals("TWILIO_VERIFY_NOT_CONFIGURED", verifyEx.getCode());
    }

    @Test
    @DisplayName("6. AuthService phối hợp provider xác minh ngoài lưu EXT:..., đếm sai và đăng nhập thành công khi approved")
    void authService_externalOtpFlow_tracksAttemptsAndLogsIn() {
        UserRepository userRepo = mock(UserRepository.class);
        OtpRequestRepository otpRepo = mock(OtpRequestRepository.class);
        OtpProvider extProvider = mock(OtpProvider.class);
        Environment env = mock(Environment.class);

        when(extProvider.getProviderCode()).thenReturn("TWILIO_VERIFY");
        when(extProvider.usesExternalVerification()).thenReturn(true);
        when(extProvider.dispatchOtp(eq("0976137402"), anyString(), eq("SMS"))).thenReturn("123456");
        when(env.getActiveProfiles()).thenReturn(new String[]{"dev"});

        JwtService jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey",
                "MobileStoreOmnichannelO2OSuperSecretKeyForJwtHs256Algorithm2026!");
        ReflectionTestUtils.setField(jwtService, "expirationMs", 86400000L);

        AuthService authService = new AuthService(
                userRepo,
                otpRepo,
                List.of(extProvider),
                jwtService,
                new BCryptPasswordEncoder(),
                env,
                null,
                null
        );
        ReflectionTestUtils.setField(authService, "configuredLoginOtpProvider", "TWILIO_VERIFY");

        when(otpRepo.findTopByPhoneNumberAndPurposeOrderByCreatedAtDesc("0976137402", OtpPurpose.LOGIN))
                .thenReturn(Optional.empty());

        AtomicReference<OtpRequest> savedOtpRef = new AtomicReference<>();
        when(otpRepo.save(any(OtpRequest.class))).thenAnswer(inv -> {
            OtpRequest req = inv.getArgument(0);
            savedOtpRef.set(req);
            return req;
        });

        SendOtpRequest sendReq = new SendOtpRequest();
        sendReq.setPhoneNumber("0976137402");
        sendReq.setDeviceFingerprint("fp-ext-1");
        authService.sendPhoneOtp(sendReq, "127.0.0.1");

        OtpRequest stored = savedOtpRef.get();
        assertNotNull(stored);
        assertTrue(stored.getOtpHash().startsWith("EXT:TWILIO_VERIFY:"));
        assertEquals("TWILIO_VERIFY", stored.getProvider());

        when(otpRepo.findTopByPhoneNumberAndPurposeAndIsUsedFalseOrderByCreatedAtDesc("0976137402", OtpPurpose.LOGIN))
                .thenAnswer(inv -> Boolean.TRUE.equals(savedOtpRef.get().getIsUsed())
                        ? Optional.empty()
                        : Optional.of(savedOtpRef.get()));

        when(extProvider.verifyExternalOtp("0976137402", "111111")).thenReturn(false);
        VerifyOtpRequest wrongReq = new VerifyOtpRequest();
        wrongReq.setPhoneNumber("0976137402");
        wrongReq.setOtpCode("111111");
        AppException wrongEx = assertThrows(AppException.class, () -> authService.verifyPhoneOtp(wrongReq));
        assertEquals("OTP_INVALID", wrongEx.getCode());
        assertEquals((short) 1, savedOtpRef.get().getAttemptCount());

        when(extProvider.verifyExternalOtp("0976137402", "654321")).thenReturn(true);
        User customer = User.builder()
                .id(88L)
                .phoneNumber("0976137402")
                .isPhoneVerified(true)
                .fullName("Khách hàng 7402")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .tokenVersion(1)
                .loyaltyTierId((short) 1)
                .loyaltyPoints(0)
                .build();
        when(userRepo.findByPhoneNumber("0976137402")).thenReturn(Optional.of(customer));
        when(userRepo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        VerifyOtpRequest rightReq = new VerifyOtpRequest();
        rightReq.setPhoneNumber("0976137402");
        rightReq.setOtpCode("654321");
        AuthResponse res = authService.verifyPhoneOtp(rightReq);

        assertNotNull(res.getAccessToken());
        assertEquals("0976137402", res.getUser().getPhoneNumber());
        assertTrue(Boolean.TRUE.equals(savedOtpRef.get().getIsUsed()));
    }
}
