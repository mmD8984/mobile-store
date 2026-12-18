package com.mobileshop.backend.service;

import com.mobileshop.backend.dto.response.AuthResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.entity.UserAddress;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.UserAddressRepository;
import com.mobileshop.backend.repository.UserRepository;
import com.mobileshop.backend.security.StoreScopeGuard;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * CN 02: Quản lý Hồ sơ Cá nhân (khóa cố định định danh gốc SĐT/Google, không liên kết chéo)
 * và Sổ Địa chỉ Nhận hàng (chặn xóa địa chỉ mặc định duy nhất).
 */
@Service
@RequiredArgsConstructor
public class UserProfileService {

    private final UserRepository userRepository;
    private final UserAddressRepository userAddressRepository;
    private final AuthService authService;
    private final GeocodingService geocodingService;
    private final StoreScopeGuard storeScopeGuard;

    @Data
    public static class UpdateProfileRequest {
        @NotBlank(message = "Họ và tên không được để trống")
        @Size(min = 2, max = 150, message = "Họ và tên phải từ 2 đến 150 ký tự")
        private String fullName;

        private LocalDate dateOfBirth;

        @Size(max = 500, message = "Đường dẫn ảnh đại diện tối đa 500 ký tự")
        private String avatarUrl;

        // Các trường bẫy kiểm tra: nếu client cố tình gửi để sửa định danh gốc sẽ bị chặn theo CN 02 Bước 3
        private String phoneNumber;
        private String email;
    }

    @Data
    public static class UpsertAddressRequest {
        @Size(max = 50, message = "Nhãn địa chỉ tối đa 50 ký tự")
        private String label;

        @NotBlank(message = "Tên người nhận không được để trống")
        @Size(min = 2, max = 150, message = "Tên người nhận phải từ 2 đến 150 ký tự")
        private String recipientName;

        @NotBlank(message = "Số điện thoại người nhận không được để trống")
        @Pattern(regexp = "^0[0-9]{9}$", message = "Số điện thoại người nhận phải gồm 10 chữ số bắt đầu bằng 0")
        private String recipientPhone;

        @NotBlank(message = "Tỉnh/Thành phố không được để trống")
        @Size(max = 100)
        private String province;

        @NotBlank(message = "Quận/Huyện không được để trống")
        @Size(max = 100)
        private String district;

        @NotBlank(message = "Phường/Xã không được để trống")
        @Size(max = 100)
        private String ward;

        @NotBlank(message = "Số nhà, tên đường không được để trống")
        @Size(min = 3, max = 255, message = "Địa chỉ chi tiết phải từ 3 đến 255 ký tự")
        private String streetAddress;

        private Double latitude;
        private Double longitude;
        private Boolean isDefault;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserAddressDto {
        private Long id;
        private Long userId;
        private String label;
        private String recipientName;
        private String recipientPhone;
        private String province;
        private String district;
        private String ward;
        private String streetAddress;
        private String fullAddress;
        private Double latitude;
        private Double longitude;
        private Boolean isDefault;
        private Instant createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProfileBundleDto {
        private AuthResponse.UserInfo profile;
        private List<UserAddressDto> addresses;
    }

    @Transactional(readOnly = true)
    public ProfileBundleDto getMyProfile(User currentUser) {
        storeScopeGuard.requireAuthenticated(currentUser);
        User freshUser = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản người dùng."));

        AuthResponse.UserInfo info = sanitizeUserInfoByChannel(authService.toUserInfo(freshUser));
        List<UserAddressDto> addresses = userAddressRepository
                .findByUserIdOrderByIsDefaultDescIdDesc(freshUser.getId())
                .stream()
                .map(this::toAddressDto)
                .toList();

        return ProfileBundleDto.builder()
                .profile(info)
                .addresses(addresses)
                .build();
    }

    @Transactional
    public AuthResponse.UserInfo updateMyProfile(User currentUser, UpdateProfileRequest req) {
        storeScopeGuard.requireAuthenticated(currentUser);
        User user = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản người dùng."));

        boolean isGoogleAccount = user.getGoogleSub() != null && !user.getGoogleSub().isBlank()
                || (user.getEmail() != null && user.getPhoneNumber() == null);

        // CN 02 Bước 3: Khóa cố định định danh gốc & chặn tuyệt đối liên kết chéo SĐT <-> Google
        if (isGoogleAccount) {
            if (req.getPhoneNumber() != null && !req.getPhoneNumber().isBlank()) {
                throw new AppException(HttpStatus.BAD_REQUEST, "CROSS_CHANNEL_FORBIDDEN",
                        "Tài khoản đăng nhập bằng Google không hỗ trợ cập nhật hoặc liên kết số điện thoại.");
            }
            if (req.getEmail() != null && !req.getEmail().isBlank()
                    && !req.getEmail().trim().equalsIgnoreCase(user.getEmail())) {
                throw new AppException(HttpStatus.BAD_REQUEST, "IMMUTABLE_IDENTITY",
                        "Địa chỉ Email đăng nhập của tài khoản không thể thay đổi.");
            }
        } else {
            if (req.getEmail() != null && !req.getEmail().isBlank()) {
                throw new AppException(HttpStatus.BAD_REQUEST, "CROSS_CHANNEL_FORBIDDEN",
                        "Tài khoản đăng nhập bằng Số điện thoại không hỗ trợ cập nhật hoặc liên kết Email.");
            }
            if (req.getPhoneNumber() != null && !req.getPhoneNumber().isBlank()
                    && !req.getPhoneNumber().trim().equals(user.getPhoneNumber())) {
                throw new AppException(HttpStatus.BAD_REQUEST, "IMMUTABLE_IDENTITY",
                        "Số điện thoại đăng nhập của tài khoản không thể thay đổi.");
            }
        }

        if (req.getDateOfBirth() != null && req.getDateOfBirth().isAfter(LocalDate.now())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_DATE_OF_BIRTH",
                    "Ngày sinh không được lớn hơn ngày hiện tại.");
        }

        user.setFullName(req.getFullName().trim());
        user.setDateOfBirth(req.getDateOfBirth());
        if (req.getAvatarUrl() != null) {
            String trimmedAvatar = req.getAvatarUrl().trim();
            user.setAvatarUrl(trimmedAvatar.isEmpty() ? null : trimmedAvatar);
        }

        User saved = userRepository.save(user);
        return sanitizeUserInfoByChannel(authService.toUserInfo(saved));
    }

    @Transactional(readOnly = true)
    public List<UserAddressDto> getMyAddresses(User currentUser) {
        storeScopeGuard.requireAuthenticated(currentUser);
        return userAddressRepository.findByUserIdOrderByIsDefaultDescIdDesc(currentUser.getId())
                .stream()
                .map(this::toAddressDto)
                .toList();
    }

    @Transactional
    public UserAddressDto addAddress(User currentUser, UpsertAddressRequest req) {
        storeScopeGuard.requireAuthenticated(currentUser);
        long existingCount = userAddressRepository.countByUserId(currentUser.getId());
        boolean makeDefault = existingCount == 0 || Boolean.TRUE.equals(req.getIsDefault());

        Double lat = req.getLatitude();
        Double lng = req.getLongitude();
        if (lat != null && lng != null) {
            geocodingService.validateCoordinates(lat, lng);
        } else {
            String fullQuery = String.format("%s, %s, %s, %s",
                    req.getStreetAddress().trim(), req.getWard().trim(), req.getDistrict().trim(), req.getProvince().trim());
            GeocodingService.GeocodingResultDto geo = geocodingService.forwardGeocode(fullQuery);
            lat = geo.getLatitude();
            lng = geo.getLongitude();
        }

        if (makeDefault && existingCount > 0) {
            userAddressRepository.clearDefaultForUser(currentUser.getId());
        }

        UserAddress address = UserAddress.builder()
                .userId(currentUser.getId())
                .label(req.getLabel() != null && !req.getLabel().isBlank() ? req.getLabel().trim() : "Nhà riêng")
                .recipientName(req.getRecipientName().trim())
                .recipientPhone(req.getRecipientPhone().trim())
                .province(req.getProvince().trim())
                .district(req.getDistrict().trim())
                .ward(req.getWard().trim())
                .streetAddress(req.getStreetAddress().trim())
                .latitude(lat)
                .longitude(lng)
                .isDefault(makeDefault)
                .build();

        return toAddressDto(userAddressRepository.save(address));
    }

    @Transactional
    public UserAddressDto updateAddress(User currentUser, Long addressId, UpsertAddressRequest req) {
        storeScopeGuard.requireAuthenticated(currentUser);
        UserAddress address = userAddressRepository.findByIdAndUserId(addressId, currentUser.getId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND",
                        "Không tìm thấy địa chỉ nhận hàng trong sổ địa chỉ của bạn."));

        Double lat = req.getLatitude();
        Double lng = req.getLongitude();
        if (lat != null && lng != null) {
            geocodingService.validateCoordinates(lat, lng);
        } else {
            String fullQuery = String.format("%s, %s, %s, %s",
                    req.getStreetAddress().trim(), req.getWard().trim(), req.getDistrict().trim(), req.getProvince().trim());
            GeocodingService.GeocodingResultDto geo = geocodingService.forwardGeocode(fullQuery);
            lat = geo.getLatitude();
            lng = geo.getLongitude();
        }

        if (Boolean.FALSE.equals(req.getIsDefault()) && Boolean.TRUE.equals(address.getIsDefault())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "DEFAULT_ADDRESS_REQUIRED",
                    "Không thể bỏ trạng thái mặc định của địa chỉ mặc định hiện tại. Vui lòng chọn một địa chỉ khác làm mặc định.");
        }

        if (Boolean.TRUE.equals(req.getIsDefault()) && !Boolean.TRUE.equals(address.getIsDefault())) {
            userAddressRepository.clearDefaultForUser(currentUser.getId());
            // Tải lại entity sau khi clearAutomatically
            address = userAddressRepository.findByIdAndUserId(addressId, currentUser.getId())
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy địa chỉ."));
            address.setIsDefault(true);
        }

        address.setLabel(req.getLabel() != null && !req.getLabel().isBlank() ? req.getLabel().trim() : "Nhà riêng");
        address.setRecipientName(req.getRecipientName().trim());
        address.setRecipientPhone(req.getRecipientPhone().trim());
        address.setProvince(req.getProvince().trim());
        address.setDistrict(req.getDistrict().trim());
        address.setWard(req.getWard().trim());
        address.setStreetAddress(req.getStreetAddress().trim());
        address.setLatitude(lat);
        address.setLongitude(lng);

        return toAddressDto(userAddressRepository.save(address));
    }

    @Transactional
    public UserAddressDto setDefaultAddress(User currentUser, Long addressId) {
        storeScopeGuard.requireAuthenticated(currentUser);
        UserAddress target = userAddressRepository.findByIdAndUserId(addressId, currentUser.getId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND",
                        "Không tìm thấy địa chỉ nhận hàng trong sổ địa chỉ của bạn."));

        if (!Boolean.TRUE.equals(target.getIsDefault())) {
            userAddressRepository.clearDefaultForUser(currentUser.getId());
            target = userAddressRepository.findByIdAndUserId(addressId, currentUser.getId())
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy địa chỉ."));
            target.setIsDefault(true);
            target = userAddressRepository.save(target);
        }
        return toAddressDto(target);
    }

    @Transactional
    public void deleteAddress(User currentUser, Long addressId) {
        storeScopeGuard.requireAuthenticated(currentUser);
        UserAddress target = userAddressRepository.findByIdAndUserId(addressId, currentUser.getId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND",
                        "Không tìm thấy địa chỉ nhận hàng trong sổ địa chỉ của bạn."));

        // CN 02 Bước 6: Không cho phép xóa địa chỉ mặc định duy nhất (hoặc địa chỉ đang là mặc định)
        if (Boolean.TRUE.equals(target.getIsDefault())) {
            long totalAddresses = userAddressRepository.countByUserId(currentUser.getId());
            if (totalAddresses <= 1) {
                throw new AppException(HttpStatus.BAD_REQUEST, "CANNOT_DELETE_ONLY_DEFAULT_ADDRESS",
                        "Không thể xóa địa chỉ mặc định duy nhất trong sổ địa chỉ.");
            }
            throw new AppException(HttpStatus.BAD_REQUEST, "CANNOT_DELETE_ACTIVE_DEFAULT_ADDRESS",
                    "Địa chỉ này đang được đặt làm mặc định. Vui lòng chọn một địa chỉ khác làm mặc định trước khi xóa.");
        }

        userAddressRepository.delete(target);
    }

    private AuthResponse.UserInfo sanitizeUserInfoByChannel(AuthResponse.UserInfo info) {
        if ("GOOGLE".equalsIgnoreCase(info.getAccountType())) {
            info.setPhoneNumber(null);
            info.setIsPhoneVerified(false);
        } else {
            info.setEmail(null);
            info.setIsEmailVerified(false);
        }
        return info;
    }

    public UserAddressDto toAddressDto(UserAddress a) {
        String full = String.format("%s, %s, %s, %s",
                a.getStreetAddress(), a.getWard(), a.getDistrict(), a.getProvince());
        return UserAddressDto.builder()
                .id(a.getId())
                .userId(a.getUserId())
                .label(a.getLabel())
                .recipientName(a.getRecipientName())
                .recipientPhone(a.getRecipientPhone())
                .province(a.getProvince())
                .district(a.getDistrict())
                .ward(a.getWard())
                .streetAddress(a.getStreetAddress())
                .fullAddress(full)
                .latitude(a.getLatitude())
                .longitude(a.getLongitude())
                .isDefault(a.getIsDefault())
                .createdAt(a.getCreatedAt())
                .build();
    }
}
