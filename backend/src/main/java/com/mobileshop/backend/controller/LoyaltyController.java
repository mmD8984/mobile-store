package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.LoyaltyTier;
import com.mobileshop.backend.entity.SystemConfig;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.LoyaltyService;
import com.mobileshop.backend.service.SystemConfigService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class LoyaltyController {

    private final LoyaltyService loyaltyService;
    private final SystemConfigService systemConfigService;

    @GetMapping("/api/v1/loyalty/me")
    public ResponseEntity<ApiResponse<LoyaltyService.LoyaltySummaryDto>> getMyLoyalty(
            @AuthenticationPrincipal User currentUser
    ) {
        return ResponseEntity.ok(ApiResponse.ok(loyaltyService.getMyLoyaltySummary(currentUser)));
    }

    @PostMapping("/api/v1/loyalty/send-redeem-otp")
    public ResponseEntity<ApiResponse<Map<String, Object>>> sendCustomerRedeemOtp(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody LoyaltyService.SendRedeemOtpRequest req,
            HttpServletRequest servletRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã gửi mã xác thực OTP 6 chữ số để sử dụng điểm thưởng.",
                loyaltyService.sendRedeemPointsOtp(currentUser, req, servletRequest.getRemoteAddr())
        ));
    }

    @PostMapping("/api/v1/pos/loyalty/send-redeem-otp")
    public ResponseEntity<ApiResponse<Map<String, Object>>> sendPosCustomerRedeemOtp(
            @AuthenticationPrincipal User staffUser,
            @Valid @RequestBody LoyaltyService.SendRedeemOtpRequest req,
            HttpServletRequest servletRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã gửi mã OTP 6 chữ số tới khách hàng để xác nhận tiêu điểm tại quầy.",
                loyaltyService.sendRedeemPointsOtp(staffUser, req, servletRequest.getRemoteAddr())
        ));
    }

    // --- ADMIN LOYALTY TIERS & SYSTEM CONFIGS ---

    @GetMapping("/api/v1/admin/loyalty/tiers")
    public ResponseEntity<ApiResponse<List<LoyaltyTier>>> getAllTiersAdmin(
            @AuthenticationPrincipal User admin
    ) {
        return ResponseEntity.ok(ApiResponse.ok(loyaltyService.getAllTiersAdmin(admin)));
    }

    @PutMapping("/api/v1/admin/loyalty/tiers/{id}")
    public ResponseEntity<ApiResponse<LoyaltyTier>> updateTierAdmin(
            @AuthenticationPrincipal User admin,
            @PathVariable Short id,
            @Valid @RequestBody LoyaltyService.UpdateLoyaltyTierRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã cập nhật cấu hình hạng thẻ thành viên.",
                loyaltyService.updateTierAdmin(admin, id, req)
        ));
    }

    @GetMapping("/api/v1/admin/system-configs")
    public ResponseEntity<ApiResponse<List<SystemConfig>>> getSystemConfigs(
            @AuthenticationPrincipal User admin
    ) {
        return ResponseEntity.ok(ApiResponse.ok(systemConfigService.getAllConfigs(admin)));
    }

    @PutMapping("/api/v1/admin/system-configs/{configKey}")
    public ResponseEntity<ApiResponse<SystemConfig>> updateSystemConfig(
            @AuthenticationPrincipal User admin,
            @PathVariable String configKey,
            @Valid @RequestBody SystemConfigService.UpdateConfigRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã cập nhật tham số vận hành hệ thống.",
                systemConfigService.updateConfig(admin, configKey, req)
        ));
    }
}
