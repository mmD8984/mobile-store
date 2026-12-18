package com.mobileshop.backend.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {

    private String accessToken;

    @Builder.Default
    private String tokenType = "Bearer";

    private long expiresIn;

    private UserInfo user;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserInfo {
        private Long id;
        private String fullName;
        /**
         * Loại tài khoản độc lập: "PHONE" (chỉ có SĐT, không có Email) hoặc "GOOGLE" (chỉ có Email Google, không có SĐT).
         * Giúp Frontend ẩn trường Email đối với tài khoản SĐT và ẩn trường SĐT đối với tài khoản Google (CN 01, CN 02).
         */
        private String accountType;
        private String phoneNumber;
        private Boolean isPhoneVerified;
        private String email;
        private Boolean isEmailVerified;
        private LocalDate dateOfBirth;
        private String role;
        private String employeeCode;
        private String jobTitle;
        private Long storeId;
        private String storeName;
        private String status;
        private String avatarUrl;
        private Short loyaltyTierId;
        private Integer loyaltyPoints;
    }
}
