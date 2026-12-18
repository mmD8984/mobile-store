package com.mobileshop.backend.service;

import com.google.api.client.auth.openidconnect.IdToken;
import com.google.api.client.auth.openidconnect.IdTokenVerifier;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.json.webtoken.JsonWebSignature;
import com.mobileshop.backend.controller.AuthController;
import com.mobileshop.backend.dto.request.GoogleLoginRequest;
import com.mobileshop.backend.dto.request.SendOtpRequest;
import com.mobileshop.backend.dto.request.VerifyOtpRequest;
import com.mobileshop.backend.dto.response.AuthResponse;
import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.exception.GlobalExceptionHandler;
import com.mobileshop.backend.repository.OtpRequestRepository;
import com.mobileshop.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceGoogleLoginTests {

    private static final String TEST_CLIENT_ID = "123456789012-testwebclient.apps.googleusercontent.com";

    @Mock
    private UserRepository userRepository;

    @Mock
    private OtpRequestRepository otpRequestRepository;

    @Mock
    private OtpProvider otpProvider;

    @Mock
    private Environment environment;

    private JwtService jwtService;
    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    private KeyPair trustedGoogleKeyPair;
    private KeyPair untrustedKeyPair;

    @BeforeEach
    void setUp() throws Exception {
        SecurityContextHolder.clearContext();

        KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
        keyGen.initialize(2048);
        trustedGoogleKeyPair = keyGen.generateKeyPair();
        untrustedKeyPair = keyGen.generateKeyPair();

        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey",
                "MobileStoreOmnichannelO2OSuperSecretKeyForJwtHs256Algorithm2026!");
        ReflectionTestUtils.setField(jwtService, "expirationMs", 86400000L);

        passwordEncoder = new BCryptPasswordEncoder();

        authService = new AuthService(
                userRepository,
                otpRequestRepository,
                List.of(otpProvider),
                jwtService,
                passwordEncoder,
                environment,
                null,
                null
        );
        ReflectionTestUtils.setField(authService, "googleClientId", TEST_CLIENT_ID);
        ReflectionTestUtils.setField(authService, "configuredLoginOtpProvider", "dev_mode");
        ReflectionTestUtils.setField(authService, "otpExpiryMinutes", 5);
        ReflectionTestUtils.setField(authService, "otpMaxAttempts", 5);
        ReflectionTestUtils.setField(authService, "resendCooldownSeconds", 60);

        IdTokenVerifier claimsVerifier = new IdTokenVerifier.Builder()
                .setIssuers(List.of("https://accounts.google.com", "accounts.google.com"))
                .setAudience(Collections.singletonList(TEST_CLIENT_ID))
                .build();

        GoogleIdTokenVerifier.Builder verifierBuilder = new GoogleIdTokenVerifier.Builder(
                new NetHttpTransport(),
                GsonFactory.getDefaultInstance()
        )
                .setIssuers(List.of("https://accounts.google.com", "accounts.google.com"))
                .setAudience(Collections.singletonList(TEST_CLIENT_ID));

        GoogleIdTokenVerifier testGoogleVerifier = new GoogleIdTokenVerifier(verifierBuilder) {
            @Override
            public boolean verify(GoogleIdToken googleIdToken) throws GeneralSecurityException {
                boolean iss = googleIdToken.verifyIssuer(List.of("https://accounts.google.com", "accounts.google.com"));
                boolean aud = googleIdToken.verifyAudience(Collections.singletonList(TEST_CLIENT_ID));
                boolean time = googleIdToken.verifyTime(System.currentTimeMillis(), 300);
                boolean sig = googleIdToken.verifySignature(trustedGoogleKeyPair.getPublic());
                return iss && aud && time && sig;
            }
        };

        authService.setCustomGoogleVerifier(testGoogleVerifier);
    }

    private String buildSignedGoogleIdToken(
            KeyPair signingKeyPair,
            String issuer,
            String audience,
            String sub,
            String email,
            Boolean emailVerified,
            String name,
            String picture,
            Instant issuedAt,
            Instant expiresAt
    ) {
        try {
            JsonWebSignature.Header header = new JsonWebSignature.Header();
            header.setAlgorithm("RS256");
            header.setType("JWT");
            header.setKeyId("test-key-1");

            GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
            payload.setIssuer(issuer);
            payload.setAudience(audience);
            if (sub != null) {
                payload.setSubject(sub);
            }
            if (email != null) {
                payload.setEmail(email);
            }
            if (emailVerified != null) {
                payload.setEmailVerified(emailVerified);
            }
            if (name != null) {
                payload.set("name", name);
            }
            if (picture != null) {
                payload.set("picture", picture);
            }
            payload.setIssuedAtTimeSeconds(issuedAt.getEpochSecond());
            payload.setExpirationTimeSeconds(expiresAt.getEpochSecond());

            return JsonWebSignature.signUsingRsaSha256(
                    signingKeyPair.getPrivate(),
                    GsonFactory.getDefaultInstance(),
                    header,
                    payload
            );
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    @DisplayName("1. Từ chối email thuần và MOCK_GOOGLE - không tạo tài khoản hoặc cấp phiên")
    void shouldRejectPlainEmailAndMockGooglePrefix() {
        GoogleLoginRequest plainEmailReq = new GoogleLoginRequest("nguyenvanb.google@gmail.com");
        AppException ex1 = assertThrows(AppException.class, () -> authService.googleLogin(plainEmailReq));
        assertEquals(HttpStatus.UNAUTHORIZED, ex1.getStatus());

        GoogleLoginRequest mockPrefixReq = new GoogleLoginRequest("MOCK_GOOGLE:nguyenvanb.google@gmail.com:Nguyen Van B");
        AppException ex2 = assertThrows(AppException.class, () -> authService.googleLogin(mockPrefixReq));
        assertEquals(HttpStatus.UNAUTHORIZED, ex2.getStatus());

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("2. Từ chối Google ID Token sai chữ ký số")
    void shouldRejectInvalidSignatureToken() {
        Instant now = Instant.now();
        String badSigToken = buildSignedGoogleIdToken(
                untrustedKeyPair,
                "https://accounts.google.com",
                TEST_CLIENT_ID,
                "google-sub-1001",
                "user@gmail.com",
                true,
                "Nguyễn Văn A",
                "https://lh3.googleusercontent.com/a/avatar1",
                now.minusSeconds(30),
                now.plusSeconds(3600)
        );

        AppException ex = assertThrows(AppException.class,
                () -> authService.googleLogin(new GoogleLoginRequest(badSigToken)));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("3. Từ chối Google ID Token đã hết hạn (exp)")
    void shouldRejectExpiredToken() {
        Instant now = Instant.now();
        String expiredToken = buildSignedGoogleIdToken(
                trustedGoogleKeyPair,
                "https://accounts.google.com",
                TEST_CLIENT_ID,
                "google-sub-1001",
                "user@gmail.com",
                true,
                "Nguyễn Văn A",
                "https://lh3.googleusercontent.com/a/avatar1",
                now.minusSeconds(7200),
                now.minusSeconds(1800)
        );

        AppException ex = assertThrows(AppException.class,
                () -> authService.googleLogin(new GoogleLoginRequest(expiredToken)));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("4. Từ chối Google ID Token sai aud (Client ID không khớp)")
    void shouldRejectWrongAudienceToken() {
        Instant now = Instant.now();
        String wrongAudToken = buildSignedGoogleIdToken(
                trustedGoogleKeyPair,
                "https://accounts.google.com",
                "999999999999-wrongclient.apps.googleusercontent.com",
                "google-sub-1001",
                "user@gmail.com",
                true,
                "Nguyễn Văn A",
                "https://lh3.googleusercontent.com/a/avatar1",
                now.minusSeconds(30),
                now.plusSeconds(3600)
        );

        AppException ex = assertThrows(AppException.class,
                () -> authService.googleLogin(new GoogleLoginRequest(wrongAudToken)));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("5. Từ chối Google ID Token có email_verified = false hoặc thiếu sub/email")
    void shouldRejectUnverifiedEmailOrMissingSub() {
        Instant now = Instant.now();
        String unverifiedEmailToken = buildSignedGoogleIdToken(
                trustedGoogleKeyPair,
                "https://accounts.google.com",
                TEST_CLIENT_ID,
                "google-sub-1001",
                "user@gmail.com",
                false,
                "Nguyễn Văn A",
                "https://lh3.googleusercontent.com/a/avatar1",
                now.minusSeconds(30),
                now.plusSeconds(3600)
        );

        AppException ex1 = assertThrows(AppException.class,
                () -> authService.googleLogin(new GoogleLoginRequest(unverifiedEmailToken)));
        assertEquals(HttpStatus.UNAUTHORIZED, ex1.getStatus());

        String missingSubToken = buildSignedGoogleIdToken(
                trustedGoogleKeyPair,
                "https://accounts.google.com",
                TEST_CLIENT_ID,
                null,
                "user@gmail.com",
                true,
                "Nguyễn Văn A",
                "https://lh3.googleusercontent.com/a/avatar1",
                now.minusSeconds(30),
                now.plusSeconds(3600)
        );

        AppException ex2 = assertThrows(AppException.class,
                () -> authService.googleLogin(new GoogleLoginRequest(missingSubToken)));
        assertEquals(HttpStatus.UNAUTHORIZED, ex2.getStatus());

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("6. Đăng nhập Google lần đầu tạo tài khoản đúng sub, fullName, email, avatarUrl, accountType=GOOGLE")
    void shouldCreateNewGoogleAccountOnFirstLogin() {
        Instant now = Instant.now();
        String validToken = buildSignedGoogleIdToken(
                trustedGoogleKeyPair,
                "https://accounts.google.com",
                TEST_CLIENT_ID,
                "109876543210001",
                "tranvanha@gmail.com",
                true,
                "Trần Văn Hà",
                "https://lh3.googleusercontent.com/a/ha-avatar",
                now.minusSeconds(10),
                now.plusSeconds(3600)
        );

        when(userRepository.findByGoogleSub("109876543210001")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("tranvanha@gmail.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(25L);
            return u;
        });

        AuthResponse res = authService.googleLogin(new GoogleLoginRequest(validToken));

        assertNotNull(res.getAccessToken());
        assertNotNull(res.getUser());
        assertEquals(25L, res.getUser().getId());
        assertEquals("Trần Văn Hà", res.getUser().getFullName());
        assertEquals("tranvanha@gmail.com", res.getUser().getEmail());
        assertEquals("https://lh3.googleusercontent.com/a/ha-avatar", res.getUser().getAvatarUrl());
        assertEquals("GOOGLE", res.getUser().getAccountType());
        assertTrue(res.getUser().getIsEmailVerified());

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertEquals("109876543210001", captor.getValue().getGoogleSub());
    }

    @Test
    @DisplayName("7. Đăng nhập lại cùng sub vào đúng tài khoản cũ và giữ nguyên fullName, avatarUrl nếu lần sau thiếu")
    void shouldPreserveProfileFieldsOnSubsequentLoginWhenClaimsMissing() {
        User existingUser = User.builder()
                .id(25L)
                .googleSub("109876543210001")
                .email("tranvanha@gmail.com")
                .isEmailVerified(true)
                .fullName("Trần Văn Hà")
                .avatarUrl("https://lh3.googleusercontent.com/a/ha-avatar")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .tokenVersion(1)
                .loyaltyPoints(350)
                .completedOrdersCount(4)
                .build();

        Instant now = Instant.now();
        String tokenWithoutNameAndPicture = buildSignedGoogleIdToken(
                trustedGoogleKeyPair,
                "https://accounts.google.com",
                TEST_CLIENT_ID,
                "109876543210001",
                "tranvanha@gmail.com",
                true,
                null,
                null,
                now.minusSeconds(10),
                now.plusSeconds(3600)
        );

        when(userRepository.findByGoogleSub("109876543210001")).thenReturn(Optional.of(existingUser));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse res = authService.googleLogin(new GoogleLoginRequest(tokenWithoutNameAndPicture));

        assertEquals(25L, res.getUser().getId());
        assertEquals("Trần Văn Hà", res.getUser().getFullName());
        assertEquals("https://lh3.googleusercontent.com/a/ha-avatar", res.getUser().getAvatarUrl());
        assertEquals(350, res.getUser().getLoyaltyPoints());
        assertEquals("GOOGLE", res.getUser().getAccountType());

        // Kiểm tra getCurrentUserInfo (/api/v1/auth/me khi nhấn F5) trả về đúng hồ sơ
        AuthResponse.UserInfo meInfo = authService.getCurrentUserInfo(existingUser);
        assertEquals("Trần Văn Hà", meInfo.getFullName());
        assertEquals("https://lh3.googleusercontent.com/a/ha-avatar", meInfo.getAvatarUrl());
        assertEquals("tranvanha@gmail.com", meInfo.getEmail());
        assertEquals("GOOGLE", meInfo.getAccountType());
    }

    @Test
    @DisplayName("8. Email trùng tài khoản PHONE hoặc tài khoản DEV cũ chưa xác minh: từ chối nếu chưa xác minh sở hữu, cho phép liên kết & bảo toàn dữ liệu khi đã xác minh sở hữu")
    void shouldRequireOwnershipVerificationBeforeLinkingExistingPhoneOrDevAccount() {
        User existingDevOrPhoneUser = User.builder()
                .id(15L)
                .phoneNumber("0988777666")
                .isPhoneVerified(true)
                .email("existing@gmail.com")
                .isEmailVerified(false)
                .googleSub(null)
                .fullName("Khách Hàng Cũ")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .tokenVersion(1)
                .loyaltyPoints(500)
                .completedOrdersCount(8)
                .build();

        Instant now = Instant.now();
        String validToken = buildSignedGoogleIdToken(
                trustedGoogleKeyPair,
                "https://accounts.google.com",
                TEST_CLIENT_ID,
                "real-google-sub-888",
                "existing@gmail.com",
                true,
                "Khách Hàng Google Thật",
                "https://lh3.googleusercontent.com/a/real-pic",
                now.minusSeconds(10),
                now.plusSeconds(3600)
        );

        when(userRepository.findByGoogleSub("real-google-sub-888")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("existing@gmail.com")).thenReturn(Optional.of(existingDevOrPhoneUser));

        // Chưa xác minh quyền sở -> Từ chối 409 CONFLICT
        AppException conflictEx = assertThrows(AppException.class,
                () -> authService.googleLogin(new GoogleLoginRequest(validToken)));
        assertEquals(HttpStatus.CONFLICT, conflictEx.getStatus());
        verify(userRepository, never()).save(any());

        // Sau khi người dùng xác minh quyền sở hữu tài khoản (đã đăng nhập vào tài khoản hiện có) -> Liên kết thành công & bảo toàn đơn hàng/điểm thưởng
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        existingDevOrPhoneUser,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                )
        );
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse linkedRes = authService.googleLogin(new GoogleLoginRequest(validToken));
        assertEquals(15L, linkedRes.getUser().getId());
        assertEquals(500, linkedRes.getUser().getLoyaltyPoints());
        assertEquals(8, existingDevOrPhoneUser.getCompletedOrdersCount());
        assertEquals("real-google-sub-888", existingDevOrPhoneUser.getGoogleSub());
        assertEquals("https://lh3.googleusercontent.com/a/real-pic", linkedRes.getUser().getAvatarUrl());
    }

    @Test
    @DisplayName("9. Khi thiếu GOOGLE_CLIENT_ID: vô hiệu hóa riêng đăng nhập Google, đăng nhập Số điện thoại vẫn hoạt động bình thường")
    void shouldDisableOnlyGoogleLoginWhenClientIdMissingWhilePhoneLoginWorks() {
        ReflectionTestUtils.setField(authService, "googleClientId", "");

        AppException googleDisabledEx = assertThrows(AppException.class,
                () -> authService.googleLogin(new GoogleLoginRequest("eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxIn0.sig")));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, googleDisabledEx.getStatus());

        // Đăng nhập bằng số điện thoại OTP vẫn hoạt động bình thường
        String phone = "0988777666";
        String rawOtp = "123456";
        OtpRequest otpRecord = OtpRequest.builder()
                .id(1L)
                .phoneNumber(phone)
                .purpose(OtpPurpose.LOGIN)
                .otpHash(passwordEncoder.encode(rawOtp))
                .attemptCount((short) 0)
                .maxAttempts((short) 5)
                .isUsed(false)
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        User phoneUser = User.builder()
                .id(5L)
                .phoneNumber(phone)
                .isPhoneVerified(true)
                .fullName("Hoàng Minh Tuấn")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .tokenVersion(1)
                .loyaltyPoints(450)
                .build();

        when(otpRequestRepository.findTopByPhoneNumberAndPurposeAndIsUsedFalseOrderByCreatedAtDesc(phone, OtpPurpose.LOGIN))
                .thenReturn(Optional.of(otpRecord));
        when(userRepository.findByPhoneNumber(phone)).thenReturn(Optional.of(phoneUser));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        VerifyOtpRequest verifyReq = new VerifyOtpRequest();
        verifyReq.setPhoneNumber(phone);
        verifyReq.setOtpCode(rawOtp);

        AuthResponse phoneRes = authService.verifyPhoneOtp(verifyReq);
        assertNotNull(phoneRes.getAccessToken());
        assertEquals("PHONE", phoneRes.getUser().getAccountType());
        assertEquals("Hoàng Minh Tuấn", phoneRes.getUser().getFullName());
    }

    @Test
    @DisplayName("10. Từ chối đăng nhập Google khi tài khoản bị khóa (UserStatus.LOCKED)")
    void shouldRejectLockedGoogleAccount() {
        User lockedUser = User.builder()
                .id(88L)
                .googleSub("locked-google-sub")
                .email("locked@gmail.com")
                .isEmailVerified(true)
                .fullName("Tài khoản bị khóa")
                .role(Role.CUSTOMER)
                .status(UserStatus.LOCKED)
                .tokenVersion(1)
                .build();

        Instant now = Instant.now();
        String validToken = buildSignedGoogleIdToken(
                trustedGoogleKeyPair,
                "https://accounts.google.com",
                TEST_CLIENT_ID,
                "locked-google-sub",
                "locked@gmail.com",
                true,
                "Tài khoản bị khóa",
                null,
                now.minusSeconds(10),
                now.plusSeconds(3600)
        );

        when(userRepository.findByGoogleSub("locked-google-sub")).thenReturn(Optional.of(lockedUser));

        AppException ex = assertThrows(AppException.class,
                () -> authService.googleLogin(new GoogleLoginRequest(validToken)));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("11. Kiểm thử REST API POST /api/v1/auth/google từ chối email thuần (401) và trả đúng JSON hồ sơ khi token hợp lệ (200)")
    void shouldVerifyRestEndpointContractForGoogleLogin() throws Exception {
        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new AuthController(authService, null))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        // Gửi email thuần vào POST /api/v1/auth/google -> 401
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"nguyenvanb.google@gmail.com\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Gửi Google ID Token hợp lệ vào POST /api/v1/auth/google -> 200 kèm đầy đủ hồ sơ
        Instant now = Instant.now();
        String validToken = buildSignedGoogleIdToken(
                trustedGoogleKeyPair,
                "https://accounts.google.com",
                TEST_CLIENT_ID,
                "rest-sub-999",
                "rest.user@gmail.com",
                true,
                "Nguyễn Minh Châu",
                "https://lh3.googleusercontent.com/a/chau-avatar",
                now.minusSeconds(10),
                now.plusSeconds(3600)
        );

        when(userRepository.findByGoogleSub("rest-sub-999")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("rest.user@gmail.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(99L);
            return u;
        });

        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"" + validToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.user.id").value(99))
                .andExpect(jsonPath("$.data.user.fullName").value("Nguyễn Minh Châu"))
                .andExpect(jsonPath("$.data.user.email").value("rest.user@gmail.com"))
                .andExpect(jsonPath("$.data.user.avatarUrl").value("https://lh3.googleusercontent.com/a/chau-avatar"))
                .andExpect(jsonPath("$.data.user.accountType").value("GOOGLE"));
    }

    @Test
    @DisplayName("12. CN18 & CN01: Nhân viên STAFF được Admin tạo sẵn bằng Email Google tự động liên kết google_sub ở lần đăng nhập đầu tiên")
    void shouldAutoLinkPreCreatedStaffGoogleAccountOnFirstLogin() throws Exception {
        Instant now = Instant.now();
        String staffGoogleToken = buildSignedGoogleIdToken(
                trustedGoogleKeyPair,
                "https://accounts.google.com",
                TEST_CLIENT_ID,
                "google-sub-staff-q3",
                "nv.quan3@mobilestore.vn",
                true,
                "Lê Thị Quầy Q3",
                "https://lh3.googleusercontent.com/a/staff-q3",
                now.minusSeconds(5),
                now.plusSeconds(3600)
        );

        User preCreatedStaff = User.builder()
                .id(88L)
                .phoneNumber(null)
                .isPhoneVerified(false)
                .email("nv.quan3@mobilestore.vn")
                .isEmailVerified(true)
                .googleSub(null)
                .fullName("Lê Thị Nhân Viên Q3")
                .employeeCode("EMP-Q3-09")
                .role(Role.STAFF)
                .storeId(2L)
                .status(UserStatus.ACTIVE)
                .tokenVersion(1)
                .build();

        when(userRepository.findByGoogleSub("google-sub-staff-q3")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("nv.quan3@mobilestore.vn")).thenReturn(Optional.of(preCreatedStaff));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse res = authService.googleLogin(new GoogleLoginRequest(staffGoogleToken));
        assertNotNull(res.getAccessToken());
        assertEquals("STAFF", res.getUser().getRole());
        assertEquals(2L, res.getUser().getStoreId());
        assertEquals("google-sub-staff-q3", preCreatedStaff.getGoogleSub());
    }
}
