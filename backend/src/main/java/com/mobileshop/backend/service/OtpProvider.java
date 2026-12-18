package com.mobileshop.backend.service;

/**
 * Strategy Pattern Interface cho dịch vụ gửi mã OTP (CN 01, CN 43).
 * - dev_mode: Dùng cho môi trường DEV/TEST (in mã OTP ra Console log).
 * - TWILIO_VERIFY: Dùng để gửi và xác minh SMS OTP thật qua Twilio Verify API v2.
 */
public interface OtpProvider {

    String getProviderCode();

    void sendOtp(String destination, String otpCode, String channel);

    /**
     * Gửi mã OTP và trả về mã OTP thực tế đã phát hành cho người dùng.
     */
    default String dispatchOtp(String destination, String otpCode, String channel) {
        sendOtp(destination, otpCode, channel);
        return otpCode;
    }

    /**
     * Đánh dấu provider tự tạo và xác minh OTP ở hệ thống ngoài (ví dụ Twilio Verify API).
     */
    default boolean usesExternalVerification() {
        return false;
    }

    /**
     * Xác minh mã OTP với hệ thống ngoài khi usesExternalVerification() trả về true.
     */
    default boolean verifyExternalOtp(String destination, String otpCode) {
        throw new UnsupportedOperationException(
                "Provider " + getProviderCode() + " does not use external OTP verification.");
    }
}
