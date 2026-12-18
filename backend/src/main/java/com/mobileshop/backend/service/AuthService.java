package com.mobileshop.backend.service;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.mobileshop.backend.dto.request.GoogleLoginRequest;
import com.mobileshop.backend.dto.request.SendOtpRequest;
import com.mobileshop.backend.dto.request.VerifyOtpRequest;
import com.mobileshop.backend.dto.response.AuthResponse;
import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.OtpRequestRepository;
import com.mobileshop.backend.repository.StoreRepository;
import com.mobileshop.backend.repository.UserRepository;
import com.mobileshop.backend.util.OtpProviderUtils;
import com.mobileshop.backend.util.PhoneNumberUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@Slf4j
public class AuthService {

    private static final List<String> GOOGLE_ISSUERS =
            List.of("https://accounts.google.com", "accounts.google.com");

    private final UserRepository userRepository;
    private final OtpRequestRepository otpRequestRepository;
    private final List<OtpProvider> otpProviders;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;
    private final TurnstileService turnstileService;
    private final StoreRepository storeRepository;

    @Value("${otp.login-provider:}")
    private String configuredLoginOtpProvider = "";

    @Value("${otp.expiry-minutes:5}")
    private int otpExpiryMinutes = 5;

    @Value("${otp.max-attempts:5}")
    private int otpMaxAttempts = 5;

    @Value("${otp.resend-cooldown-seconds:60}")
    private int resendCooldownSeconds = 60;

    @Value("${otp.max-daily-per-ip:5}")
    private int maxDailyOtpPerIp = 5;

    @Value("${google.client-id:}")
    private String googleClientId;

    private final SecureRandom secureRandom = new SecureRandom();
    private final HttpTransport googleHttpTransport = new NetHttpTransport();
    private volatile GoogleIdTokenVerifier cachedVerifier;
    private volatile String cachedVerifierClientId;
    private volatile GoogleIdTokenVerifier customGoogleVerifier;

    private record GoogleUserProfile(String sub, String email, String fullName, String pictureUrl) {}

    @Autowired
    public AuthService(
            UserRepository userRepository,
            OtpRequestRepository otpRequestRepository,
            List<OtpProvider> otpProviders,
            JwtService jwtService,
            PasswordEncoder passwordEncoder,
            Environment environment,
            TurnstileService turnstileService,
            StoreRepository storeRepository
    ) {
        this.userRepository = userRepository;
        this.otpRequestRepository = otpRequestRepository;
        this.otpProviders = otpProviders;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.environment = environment;
        this.turnstileService = turnstileService;
        this.storeRepository = storeRepository;
    }

    void setCustomGoogleVerifier(GoogleIdTokenVerifier customGoogleVerifier) {
        this.customGoogleVerifier = customGoogleVerifier;
    }

    // =========================================================================
    // 1. LUỒNG ĐĂNG NHẬP BẰNG SỐ ĐIỆN THOẠI (OTP 6 CHỮ SỐ - TÀI KHOẢN SĐT ĐỘC LẬP)
    // =========================================================================

    @Transactional
    public void sendPhoneOtp(SendOtpRequest request, String ipAddress) {
        String phone = PhoneNumberUtils.normalizeVietnamMobile(request != null ? request.getPhoneNumber() : null);
        Instant now = Instant.now();

        // 0. CN 44: Xác minh Cloudflare Turnstile trước khi cho phép sinh & gửi OTP
        boolean turnstileVerified = true;
        if (turnstileService != null) {
            turnstileVerified = turnstileService.verifyTurnstileToken(request.getTurnstileToken(), ipAddress);
        }

        // 1. Kiểm tra giới hạn gửi lại: Tối đa 1 lần gửi lại OTP / 60 giây (CN 01 Bước 5 & CN 44 Bước 3)
        Optional<OtpRequest> latestOtpOpt = otpRequestRepository
                .findTopByPhoneNumberAndPurposeOrderByCreatedAtDesc(phone, OtpPurpose.LOGIN);

        int cooldown = resendCooldownSeconds > 0 ? resendCooldownSeconds : 60;
        if (latestOtpOpt.isPresent()) {
            Instant lastCreatedAt = latestOtpOpt.get().getCreatedAt();
            long secondsElapsed = Duration.between(lastCreatedAt, now).getSeconds();
            if (secondsElapsed < cooldown) {
                long waitSeconds = cooldown - secondsElapsed;
                throw new AppException(HttpStatus.TOO_MANY_REQUESTS, "OTP_COOLDOWN",
                        "Vui lòng đợi " + waitSeconds + " giây nữa trước khi yêu cầu gửi lại mã OTP.");
            }
        }

        // 2. Chống spam trên SĐT: Tối đa 5 lần yêu cầu OTP trong 10 phút trên 1 SĐT
        long recentCount = otpRequestRepository.countByPhoneNumberAndCreatedAtAfter(phone, now.minusSeconds(600));
        if (recentCount >= 5) {
            throw new AppException(HttpStatus.TOO_MANY_REQUESTS, "OTP_PHONE_RATE_LIMIT",
                    "Số điện thoại này đã yêu cầu OTP quá 5 lần trong 10 phút. Vui lòng thử lại sau.");
        }

        // 3. CN 44 Bước 3: Kiểm tra độc lập CẢ thiết bị VÀ địa chỉ IP (tối đa 5 OTP / ngày) để tránh lách qua đổi fingerprint
        int dailyLimit = maxDailyOtpPerIp > 0 ? maxDailyOtpPerIp : 5;
        String cleanDeviceFp = request.getDeviceFingerprint() != null && !request.getDeviceFingerprint().isBlank()
                ? request.getDeviceFingerprint().trim()
                : null;
        if (cleanDeviceFp != null) {
            long deviceDailyCount = otpRequestRepository.countByDeviceFingerprintAndCreatedAtAfter(
                    cleanDeviceFp, now.minusSeconds(86400));
            if (deviceDailyCount >= dailyLimit) {
                throw new AppException(HttpStatus.TOO_MANY_REQUESTS, "OTP_DEVICE_DAILY_LIMIT",
                        "Thiết bị này đã vượt quá giới hạn " + dailyLimit + " lần nhận mã xác thực trong ngày.");
            }
        }
        String cleanIp = (ipAddress != null && !ipAddress.isBlank()) ? ipAddress.trim() : null;
        if (cleanIp != null) {
            long ipDailyCount = otpRequestRepository.countByIpAddressAndCreatedAtAfter(
                    cleanIp, now.minusSeconds(86400));
            if (ipDailyCount >= dailyLimit) {
                throw new AppException(HttpStatus.TOO_MANY_REQUESTS, "OTP_IP_DAILY_LIMIT",
                        "Địa chỉ mạng này đã vượt quá giới hạn " + dailyLimit + " lần nhận mã xác thực trong ngày.");
            }
        }

        // 4. Sinh mã OTP 6 chữ số ngẫu nhiên an toàn bằng SecureRandom
        String generatedOtp = String.format("%06d", secureRandom.nextInt(1_000_000));

        // 5. Chọn Strategy gửi OTP cho đăng nhập (chỉ chấp nhận dev_mode hoặc TWILIO_VERIFY; prod bắt buộc TWILIO_VERIFY)
        OtpProvider provider = resolveOtpProvider();

        // 6. Gửi OTP qua cổng dịch vụ trước khi vô hiệu hóa OTP cũ & lưu bản ghi mới
        boolean externalVerification = provider.usesExternalVerification();
        String otpHash;
        if (externalVerification) {
            provider.dispatchOtp(phone, generatedOtp, "SMS");
            otpHash = OtpProviderUtils.EXTERNAL_OTP_HASH_PREFIX + provider.getProviderCode() + ":" + UUID.randomUUID();
        } else {
            String effectiveOtp = provider.dispatchOtp(phone, generatedOtp, "SMS");
            otpHash = passwordEncoder.encode(effectiveOtp);
        }

        // 7. Vô hiệu hóa mọi OTP đăng nhập cũ chưa sử dụng của SĐT này, sau đó lưu bản ghi mới
        otpRequestRepository.invalidateActiveOtpsByPhoneAndPurpose(phone, OtpPurpose.LOGIN);

        int expiryMins = otpExpiryMinutes > 0 ? otpExpiryMinutes : 5;
        short maxAttempts = (short) (otpMaxAttempts > 0 ? otpMaxAttempts : 5);
        OtpRequest otpRequest = OtpRequest.builder()
                .phoneNumber(phone)
                .email(null)
                .purpose(OtpPurpose.LOGIN)
                .otpHash(otpHash)
                .provider(provider.getProviderCode())
                .ipAddress(cleanIp)
                .deviceFingerprint(cleanDeviceFp)
                .turnstileVerified(turnstileVerified)
                .attemptCount((short) 0)
                .maxAttempts(maxAttempts)
                .isUsed(false)
                .expiresAt(now.plusSeconds((long) expiryMins * 60))
                .build();
        otpRequestRepository.save(otpRequest);
    }

    @Transactional(noRollbackFor = AppException.class)
    public AuthResponse verifyPhoneOtp(VerifyOtpRequest request) {
        String phone = PhoneNumberUtils.normalizeVietnamMobile(request != null ? request.getPhoneNumber() : null);
        String otpCode = request.getOtpCode().trim();
        Instant now = Instant.now();

        OtpRequest otpRequest = otpRequestRepository
                .findTopByPhoneNumberAndPurposeAndIsUsedFalseOrderByCreatedAtDesc(phone, OtpPurpose.LOGIN)
                .orElseThrow(() -> new AppException(HttpStatus.BAD_REQUEST, "OTP_NOT_FOUND",
                        "Không tìm thấy mã OTP hợp lệ hoặc mã đã được sử dụng. Vui lòng yêu cầu mã OTP mới."));

        if (now.isAfter(otpRequest.getExpiresAt())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "OTP_EXPIRED",
                    "Mã OTP đã hết hạn (quá 5 phút). Vui lòng yêu cầu mã OTP mới.");
        }

        if (otpRequest.getAttemptCount() >= otpRequest.getMaxAttempts()) {
            throw new AppException(HttpStatus.TOO_MANY_REQUESTS, "OTP_LOCKED",
                    "Mã OTP này đã bị khóa do nhập sai quá " + otpRequest.getMaxAttempts() + " lần liên tiếp. Vui lòng yêu cầu mã mới.");
        }

        String storedOtpHash = otpRequest.getOtpHash();
        boolean matched;
        if (storedOtpHash != null && storedOtpHash.startsWith(OtpProviderUtils.EXTERNAL_OTP_HASH_PREFIX)) {
            String remainder = storedOtpHash.substring(OtpProviderUtils.EXTERNAL_OTP_HASH_PREFIX.length());
            int sepIdx = remainder.indexOf(':');
            String extProviderCode = sepIdx > 0 ? remainder.substring(0, sepIdx) : remainder;
            OtpProvider externalProvider = OtpProviderUtils.resolveExternalProviderByCode(otpProviders, extProviderCode);
            matched = externalProvider.verifyExternalOtp(phone, otpCode);
        } else {
            matched = passwordEncoder.matches(otpCode, storedOtpHash);
        }

        if (!matched) {
            short newAttempts = (short) (otpRequest.getAttemptCount() + 1);
            otpRequest.setAttemptCount(newAttempts);
            otpRequestRepository.save(otpRequest);

            int remaining = otpRequest.getMaxAttempts() - newAttempts;
            if (remaining <= 0) {
                throw new AppException(HttpStatus.TOO_MANY_REQUESTS, "OTP_LOCKED",
                        "Bạn đã nhập sai OTP " + otpRequest.getMaxAttempts() + " lần liên tiếp. Mã OTP đã bị khóa, vui lòng yêu cầu mã mới.");
            }
            throw new AppException(HttpStatus.BAD_REQUEST, "OTP_INVALID",
                    "Mã OTP không chính xác. Bạn còn " + remaining + " lần thử.");
        }

        otpRequest.setAttemptCount((short) (otpRequest.getAttemptCount() + 1));
        otpRequest.setIsUsed(true);
        otpRequest.setVerifiedAt(now);
        otpRequestRepository.save(otpRequest);

        return completePhoneLogin(phone, now);
    }

    private AuthResponse completePhoneLogin(String phone, Instant now) {
        User user = userRepository.findByPhoneNumber(phone)
                .orElseGet(() -> {
                    log.info("[CN 01] Tự động tạo tài khoản CUSTOMER SĐT độc lập mới: {}", phone);
                    User newCustomer = User.builder()
                            .phoneNumber(phone)
                            .isPhoneVerified(true)
                            .email(null)
                            .isEmailVerified(false)
                            .googleSub(null)
                            .fullName("Khách hàng " + phone.substring(phone.length() - 4))
                            .role(Role.CUSTOMER)
                            .status(UserStatus.ACTIVE)
                            .tokenVersion(1)
                            .loyaltyTierId((short) 1)
                            .build();
                    return userRepository.save(newCustomer);
                });

        validateAccountActive(user);

        user.setIsPhoneVerified(true);
        user.setLastLoginAt(now);
        userRepository.save(user);

        String accessToken = jwtService.generateToken(user);
        return buildAuthResponse(accessToken, user);
    }

    // =========================================================================
    // 2. LUỒNG ĐĂNG NHẬP BẰNG GOOGLE ID TOKEN (CHÍNH THỨC)
    // =========================================================================

    @Transactional
    public AuthResponse googleLogin(GoogleLoginRequest request) {
        String idTokenString = request != null && request.getIdToken() != null
                ? request.getIdToken().trim()
                : "";
        GoogleUserProfile profile = verifyGoogleJwtIdToken(idTokenString);

        String googleSub = profile.sub().trim();
        String email = profile.email().toLowerCase().trim();
        String fullName = profile.fullName();
        String pictureUrl = profile.pictureUrl();
        Instant now = Instant.now();

        Optional<User> existingBySubOpt = userRepository.findByGoogleSub(googleSub);
        User user;

        if (existingBySubOpt.isPresent()) {
            user = existingBySubOpt.get();
            validateAccountActive(user);

            if (fullName != null && !fullName.isBlank()) {
                user.setFullName(fullName.trim());
            } else if (user.getFullName() == null || user.getFullName().isBlank()) {
                user.setFullName(email.split("@")[0]);
            }

            if (pictureUrl != null && !pictureUrl.isBlank()) {
                user.setAvatarUrl(pictureUrl.trim());
            }

            if (user.getEmail() == null || user.getEmail().isBlank()) {
                if (!userRepository.existsByEmail(email)) {
                    user.setEmail(email);
                }
            } else if (!user.getEmail().equalsIgnoreCase(email)) {
                Optional<User> emailOwner = userRepository.findByEmail(email);
                if (emailOwner.isEmpty() || emailOwner.get().getId().equals(user.getId())) {
                    user.setEmail(email);
                }
            }
            user.setIsEmailVerified(true);
        } else {
            Optional<User> existingByEmailOpt = userRepository.findByEmail(email);
            if (existingByEmailOpt.isPresent()) {
                user = linkExistingEmailAccount(existingByEmailOpt.get(), googleSub, fullName, pictureUrl);
            } else {
                log.info("[CN 01] Tạo tài khoản CUSTOMER Google mới cho email: {}", email);
                user = User.builder()
                        .phoneNumber(null)
                        .isPhoneVerified(false)
                        .email(email)
                        .isEmailVerified(true)
                        .googleSub(googleSub)
                        .fullName(fullName != null && !fullName.isBlank() ? fullName.trim() : email.split("@")[0])
                        .avatarUrl(pictureUrl != null && !pictureUrl.isBlank() ? pictureUrl.trim() : null)
                        .role(Role.CUSTOMER)
                        .status(UserStatus.ACTIVE)
                        .tokenVersion(1)
                        .loyaltyTierId((short) 1)
                        .build();
            }
        }

        validateAccountActive(user);
        user.setLastLoginAt(now);
        user = userRepository.save(user);

        String accessToken = jwtService.generateToken(user);
        return buildAuthResponse(accessToken, user);
    }

    private User linkExistingEmailAccount(
            User existingEmailUser,
            String googleSub,
            String fullName,
            String pictureUrl
    ) {
        String existingSub = existingEmailUser.getGoogleSub();
        boolean hasVerifiedDifferentGoogleSub = existingSub != null
                && !existingSub.isBlank()
                && !existingSub.equals(googleSub);

        if (hasVerifiedDifferentGoogleSub) {
            throw new AppException(HttpStatus.CONFLICT,
                    "Email này đã được liên kết với một tài khoản Google khác.");
        }

        // CN 01 Bước 8 & CN 18 Bước 3: Nếu đây là tài khoản Nhân viên / Admin do Admin tạo sẵn theo kênh Google
        // (phoneNumber == null, googleSub == null, role == STAFF | ADMIN) thì tự động liên kết google_sub lần đầu đăng nhập!
        boolean isPreCreatedStaffOrAdminGoogle = existingEmailUser.getPhoneNumber() == null
                && (existingSub == null || existingSub.isBlank())
                && (existingEmailUser.getRole() == Role.STAFF || existingEmailUser.getRole() == Role.ADMIN);

        if (!isPreCreatedStaffOrAdminGoogle && !isCurrentUserVerifiedOwner(existingEmailUser)) {
            throw new AppException(HttpStatus.CONFLICT,
                    "Email này trùng với tài khoản hiện có (tài khoản Số điện thoại hoặc tài khoản DEV cũ) chưa có liên kết Google đã xác minh. Vui lòng xác minh quyền sở hữu tài khoản trước khi liên kết.");
        }

        validateAccountActive(existingEmailUser);

        existingEmailUser.setGoogleSub(googleSub);
        existingEmailUser.setIsEmailVerified(true);

        if (!isPreCreatedStaffOrAdminGoogle && fullName != null && !fullName.isBlank()) {
            existingEmailUser.setFullName(fullName.trim());
        }
        if (pictureUrl != null && !pictureUrl.isBlank()) {
            existingEmailUser.setAvatarUrl(pictureUrl.trim());
        }

        log.info("[CN 01] Đã liên kết google_sub chính thức cho tài khoản userId={}", existingEmailUser.getId());
        return existingEmailUser;
    }

    private boolean isCurrentUserVerifiedOwner(User targetUser) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof User authenticatedUser) {
            return authenticatedUser.getId() != null
                    && authenticatedUser.getId().equals(targetUser.getId());
        }
        return false;
    }

    // =========================================================================
    // 3. LẤY THÔNG TIN TÀI KHOẢN HIỆN TẠI & ĐĂNG XUẤT
    // =========================================================================

    public AuthResponse.UserInfo getCurrentUserInfo(User currentUser) {
        validateAccountActive(currentUser);
        return toUserInfo(currentUser);
    }

    @Transactional
    public void logout(User currentUser) {
        currentUser.setTokenVersion(currentUser.getTokenVersion() + 1);
        userRepository.save(currentUser);
        log.info("[CN 01] Đã đăng xuất và thu hồi phiên JWT của userId={}", currentUser.getId());
    }

    // =========================================================================
    // HELPER METHODS
    // =========================================================================

    private OtpProvider resolveOtpProvider() {
        return OtpProviderUtils.resolveSmsProvider(otpProviders, environment, configuredLoginOtpProvider);
    }

    private void validateAccountActive(User user) {
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new AppException(HttpStatus.FORBIDDEN,
                    "Tài khoản của bạn đã bị khóa. Vui lòng liên hệ quản trị viên.");
        }
        if (user.getStatus() == UserStatus.INACTIVE) {
            throw new AppException(HttpStatus.FORBIDDEN,
                    "Tài khoản của bạn hiện đang ngừng hoạt động.");
        }
    }

    private boolean isGoogleClientIdConfigured() {
        if (googleClientId == null) {
            return false;
        }
        String trimmed = googleClientId.trim();
        return !trimmed.isEmpty()
                && !trimmed.startsWith("YOUR_GOOGLE_CLIENT_ID")
                && !trimmed.startsWith("<");
    }

    private GoogleIdTokenVerifier getOrCreateGoogleVerifier(String clientId) {
        if (this.customGoogleVerifier != null) {
            return this.customGoogleVerifier;
        }
        GoogleIdTokenVerifier localVerifier = this.cachedVerifier;
        if (localVerifier != null && clientId.equals(this.cachedVerifierClientId)) {
            return localVerifier;
        }
        synchronized (this) {
            if (this.cachedVerifier != null && clientId.equals(this.cachedVerifierClientId)) {
                return this.cachedVerifier;
            }
            GoogleIdTokenVerifier created = new GoogleIdTokenVerifier.Builder(
                    this.googleHttpTransport,
                    GsonFactory.getDefaultInstance()
            )
                    .setIssuers(GOOGLE_ISSUERS)
                    .setAudience(Collections.singletonList(clientId))
                    .build();
            this.cachedVerifier = created;
            this.cachedVerifierClientId = clientId;
            return created;
        }
    }

    private GoogleUserProfile verifyGoogleJwtIdToken(String idTokenString) {
        if (!isGoogleClientIdConfigured()) {
            throw new AppException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Đăng nhập Google hiện chưa được cấu hình trên máy chủ (thiếu GOOGLE_CLIENT_ID). Vui lòng sử dụng đăng nhập bằng Số điện thoại.");
        }

        if (idTokenString == null || idTokenString.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Google ID Token không được để trống.");
        }

        String[] jwtParts = idTokenString.split("\\.");
        if (idTokenString.contains("@")
                || jwtParts.length != 3
                || jwtParts[0].isBlank()
                || jwtParts[1].isBlank()
                || jwtParts[2].isBlank()) {
            throw new AppException(HttpStatus.UNAUTHORIZED,
                    "Google ID Token không hợp lệ.");
        }

        try {
            String configuredClientId = googleClientId.trim();
            GoogleIdTokenVerifier verifier = getOrCreateGoogleVerifier(configuredClientId);
            GoogleIdToken idToken = verifier.verify(idTokenString);
            if (idToken == null) {
                throw new AppException(HttpStatus.UNAUTHORIZED,
                        "Google ID Token không hợp lệ, sai chữ ký, đã hết hạn hoặc không khớp Client ID.");
            }

            GoogleIdToken.Payload payload = idToken.getPayload();
            String sub = payload.getSubject();
            if (sub == null || sub.isBlank()) {
                throw new AppException(HttpStatus.UNAUTHORIZED,
                        "Google ID Token không chứa định danh người dùng (sub).");
            }

            String email = payload.getEmail();
            if (email == null || email.isBlank()) {
                throw new AppException(HttpStatus.UNAUTHORIZED,
                        "Google ID Token không chứa thông tin Email.");
            }

            if (!Boolean.TRUE.equals(payload.getEmailVerified())) {
                throw new AppException(HttpStatus.UNAUTHORIZED,
                        "Email của tài khoản Google chưa được xác minh (email_verified = false).");
            }

            String name = normalizeOptionalClaim(payload.get("name"));
            String picture = normalizeOptionalClaim(payload.get("picture"));

            return new GoogleUserProfile(sub.trim(), email.trim(), name, picture);
        } catch (AppException e) {
            throw e;
        } catch (GeneralSecurityException | IOException | IllegalArgumentException e) {
            log.warn("[CN 01] Xác thực Google ID Token thất bại ({})", e.getClass().getSimpleName());
            throw new AppException(HttpStatus.UNAUTHORIZED,
                    "Không thể xác thực Google ID Token.");
        }
    }

    private String normalizeOptionalClaim(Object claimValue) {
        if (claimValue instanceof String str) {
            String trimmed = str.trim();
            return trimmed.isEmpty() ? null : trimmed;
        }
        return null;
    }

    private AuthResponse buildAuthResponse(String accessToken, User user) {
        return AuthResponse.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(jwtService.getExpirationMs() / 1000)
                .user(toUserInfo(user))
                .build();
    }

    public AuthResponse.UserInfo toUserInfo(User user) {
        String accountType;
        if (user.getGoogleSub() != null && !user.getGoogleSub().isBlank()) {
            accountType = "GOOGLE";
        } else if (user.getPhoneNumber() != null && !user.getPhoneNumber().isBlank()) {
            accountType = "PHONE";
        } else {
            accountType = "GOOGLE";
        }

        String storeName = null;
        if (user.getStoreId() != null && storeRepository != null) {
            storeName = storeRepository.findById(user.getStoreId())
                    .map(Store::getName)
                    .orElse(null);
        }

        return AuthResponse.UserInfo.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .accountType(accountType)
                .phoneNumber(user.getPhoneNumber())
                .isPhoneVerified(user.getIsPhoneVerified())
                .email(user.getEmail())
                .isEmailVerified(user.getIsEmailVerified())
                .dateOfBirth(user.getDateOfBirth())
                .role(user.getRole().name())
                .employeeCode(user.getEmployeeCode())
                .jobTitle(user.getJobTitle())
                .storeId(user.getStoreId())
                .storeName(storeName)
                .status(user.getStatus() != null ? user.getStatus().name() : "ACTIVE")
                .avatarUrl(user.getAvatarUrl())
                .loyaltyTierId(user.getLoyaltyTierId())
                .loyaltyPoints(user.getLoyaltyPoints())
                .build();
    }
}
