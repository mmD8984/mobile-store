package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.dto.response.AuthResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.UserProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/profile")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "CN 02 - Quản lý Hồ sơ Cá nhân & Sổ Địa chỉ Nhận hàng",
    description = "Xem/sửa hồ sơ theo đúng loại tài khoản độc lập (PHONE / GOOGLE) và quản lý sổ địa chỉ giao hàng"
)
public class ProfileController {

    private final UserProfileService userProfileService;

    @GetMapping
    @Operation(summary = "1. Xem hồ sơ cá nhân & danh sách sổ địa chỉ nhận hàng")
    public ResponseEntity<ApiResponse<UserProfileService.ProfileBundleDto>> getMyProfile(
            @AuthenticationPrincipal User currentUser
    ) {
        return ResponseEntity.ok(ApiResponse.<UserProfileService.ProfileBundleDto>builder()
                .status(200)
                .message("Lấy thông tin hồ sơ cá nhân và sổ địa chỉ thành công.")
                .data(userProfileService.getMyProfile(currentUser))
                .build());
    }

    @PutMapping
    @Operation(summary = "2. Cập nhật thông tin cá nhân (Họ tên, ngày sinh, ảnh đại diện; khóa cố định SĐT/Email)")
    public ResponseEntity<ApiResponse<AuthResponse.UserInfo>> updateMyProfile(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody UserProfileService.UpdateProfileRequest request
    ) {
        AuthResponse.UserInfo updated = userProfileService.updateMyProfile(currentUser, request);
        return ResponseEntity.ok(ApiResponse.<AuthResponse.UserInfo>builder()
                .status(200)
                .message("Cập nhật hồ sơ cá nhân thành công.")
                .data(updated)
                .build());
    }

    @GetMapping("/addresses")
    @Operation(summary = "3. Lấy danh sách địa chỉ nhận hàng trong Sổ địa chỉ")
    public ResponseEntity<ApiResponse<List<UserProfileService.UserAddressDto>>> getAddresses(
            @AuthenticationPrincipal User currentUser
    ) {
        return ResponseEntity.ok(ApiResponse.<List<UserProfileService.UserAddressDto>>builder()
                .status(200)
                .message("Lấy danh sách sổ địa chỉ thành công.")
                .data(userProfileService.getMyAddresses(currentUser))
                .build());
    }

    @PostMapping("/addresses")
    @Operation(summary = "4. Thêm mới địa chỉ nhận hàng vào Sổ địa chỉ")
    public ResponseEntity<ApiResponse<UserProfileService.UserAddressDto>> addAddress(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody UserProfileService.UpsertAddressRequest request
    ) {
        UserProfileService.UserAddressDto created = userProfileService.addAddress(currentUser, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<UserProfileService.UserAddressDto>builder()
                .status(201)
                .message("Đã thêm địa chỉ nhận hàng mới vào Sổ địa chỉ.")
                .data(created)
                .build());
    }

    @PutMapping("/addresses/{addressId}")
    @Operation(summary = "5. Cập nhật địa chỉ nhận hàng trong Sổ địa chỉ")
    public ResponseEntity<ApiResponse<UserProfileService.UserAddressDto>> updateAddress(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long addressId,
            @Valid @RequestBody UserProfileService.UpsertAddressRequest request
    ) {
        UserProfileService.UserAddressDto updated = userProfileService.updateAddress(currentUser, addressId, request);
        return ResponseEntity.ok(ApiResponse.<UserProfileService.UserAddressDto>builder()
                .status(200)
                .message("Đã cập nhật địa chỉ nhận hàng thành công.")
                .data(updated)
                .build());
    }

    @PatchMapping("/addresses/{addressId}/default")
    @Operation(summary = "6. Đặt địa chỉ nhận hàng làm mặc định")
    public ResponseEntity<ApiResponse<UserProfileService.UserAddressDto>> setDefaultAddress(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long addressId
    ) {
        UserProfileService.UserAddressDto updated = userProfileService.setDefaultAddress(currentUser, addressId);
        return ResponseEntity.ok(ApiResponse.<UserProfileService.UserAddressDto>builder()
                .status(200)
                .message("Đã đặt làm địa chỉ nhận hàng mặc định.")
                .data(updated)
                .build());
    }

    @DeleteMapping("/addresses/{addressId}")
    @Operation(summary = "7. Xóa địa chỉ nhận hàng (chặn xóa địa chỉ mặc định duy nhất)")
    public ResponseEntity<ApiResponse<Void>> deleteAddress(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long addressId
    ) {
        userProfileService.deleteAddress(currentUser, addressId);
        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .status(200)
                .message("Đã xóa địa chỉ nhận hàng khỏi Sổ địa chỉ.")
                .build());
    }
}
