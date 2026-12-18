package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.request.GoogleLoginRequest;
import com.mobileshop.backend.dto.request.SendOtpRequest;
import com.mobileshop.backend.dto.request.VerifyOtpRequest;
import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.dto.response.AuthResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.service.AuthService;
import com.mobileshop.backend.service.TurnstileService;
import com.mobileshop.backend.util.PhoneNumberUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(
    name = "CN 01 & CN 44 - Đăng nhập SĐT OTP, Google OAuth2 & Chống Spam Turnstile",
    description = "Xác thực không mật khẩu (Passwordless) với 2 loại tài khoản độc lập kèm chống spam OTP"
)
public class AuthController {

    private final AuthService authService;
    private final TurnstileService turnstileService;

    @Autowired
    public AuthController(AuthService authService, TurnstileService turnstileService) {
        this.authService = authService;
        this.turnstileService = turnstileService;
    }

    @GetMapping("/turnstile-config")
    @Operation(summary = "0. Lấy cấu hình Site Key của Cloudflare Turnstile cho màn hình đăng nhập (CN 44)")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getTurnstileConfig() {
        Map<String, Object> config = turnstileService != null
                ? turnstileService.getClientConfig()
                : Map.of("enabled", false, "siteKey", "", "usingTestKey", true);
        return ResponseEntity.ok(ApiResponse.<Map<String, Object>>builder()
                .status(200)
                .message("Lấy cấu hình Cloudflare Turnstile thành công.")
                .data(config)
                .build());
    }

    @PostMapping("/send-otp")
    @Operation(
        summary = "1. Gửi mã OTP 6 chữ số về Số điện thoại",
        description = "Chuẩn hóa SĐT Việt Nam, xác minh Turnstile (CN 44), giới hạn 1 OTP/60s trên SĐT và 5 OTP/ngày trên IP & thiết bị, sinh mã OTP 6 chữ số (hạn 5 phút, băm BCrypt)."
    )
    public ResponseEntity<ApiResponse<Void>> sendOtp(
            @Valid @RequestBody SendOtpRequest request,
            HttpServletRequest httpRequest
    ) {
        String clientIp = extractClientIp(httpRequest);
        authService.sendPhoneOtp(request, clientIp);
        String normalizedPhone = PhoneNumberUtils.normalizeVietnamMobile(request.getPhoneNumber());

        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .status(200)
                .message("Yêu cầu gửi mã OTP 6 chữ số qua SMS đến số điện thoại " + normalizedPhone
                        + " đã được tiếp nhận (hiệu lực 5 phút). Vui lòng kiểm tra tin nhắn trên điện thoại.")
                .build());
    }

    @PostMapping("/verify-otp")
    @Operation(summary = "2. Xác minh OTP & Đăng nhập bằng Số điện thoại")
    public ResponseEntity<ApiResponse<AuthResponse>> verifyOtp(
            @Valid @RequestBody VerifyOtpRequest request
    ) {
        AuthResponse authResponse = authService.verifyPhoneOtp(request);

        return ResponseEntity.ok(ApiResponse.<AuthResponse>builder()
                .status(200)
                .message("Đăng nhập bằng Số điện thoại thành công.")
                .data(authResponse)
                .build());
    }

    @PostMapping("/google")
    @Operation(summary = "3. Đăng nhập bằng Tài khoản Google (Google ID Token)")
    public ResponseEntity<ApiResponse<AuthResponse>> googleLogin(
            @Valid @RequestBody GoogleLoginRequest request
    ) {
        AuthResponse authResponse = authService.googleLogin(request);

        return ResponseEntity.ok(ApiResponse.<AuthResponse>builder()
                .status(200)
                .message("Đăng nhập bằng Google thành công.")
                .data(authResponse)
                .build());
    }

    @GetMapping("/me")
    @Operation(
        summary = "4. Lấy thông tin tài khoản đang đăng nhập",
        security = @SecurityRequirement(name = "bearerAuth")
    )
    public ResponseEntity<ApiResponse<AuthResponse.UserInfo>> getCurrentUser(
            @AuthenticationPrincipal User currentUser
    ) {
        if (currentUser == null) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ hoặc đã hết hạn.");
        }
        AuthResponse.UserInfo userInfo = authService.getCurrentUserInfo(currentUser);

        return ResponseEntity.ok(ApiResponse.<AuthResponse.UserInfo>builder()
                .status(200)
                .message("Lấy thông tin tài khoản thành công.")
                .data(userInfo)
                .build());
    }

    @PostMapping("/logout")
    @Operation(
        summary = "5. Đăng xuất & Thu hồi phiên JWT",
        security = @SecurityRequirement(name = "bearerAuth")
    )
    public ResponseEntity<ApiResponse<Void>> logout(
            @AuthenticationPrincipal User currentUser
    ) {
        if (currentUser == null) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ hoặc đã hết hạn.");
        }
        authService.logout(currentUser);

        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .status(200)
                .message("Đăng xuất thành công. Phiên làm việc đã được thu hồi.")
                .build());
    }

    private String extractClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
