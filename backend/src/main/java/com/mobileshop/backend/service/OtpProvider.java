package com.mobileshop.backend.service;

/**
 * Strategy Pattern Interface cho dịch vụ gửi mã OTP (CN 01, CN 43).
 * - MOCK_OTP: Dùng cho môi trường DEV (in mã OTP ra Console log).
 * - SPEED_SMS: Dùng cho môi trường PROD (gửi SMS thật qua SpeedSMS API).
 */
public interface OtpProvider {

    String getProviderCode();

    void sendOtp(String destination, String otpCode, String channel);
}
