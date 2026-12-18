package com.mobileshop.backend.service;

public interface OtpProvider {

    String getProviderCode();

    void sendOtp(String destination, String otpCode, String channel);

    default String dispatchOtp(String destination, String otpCode, String channel) {
        sendOtp(destination, otpCode, channel);
        return otpCode;
    }

    default boolean usesExternalVerification() {
        return false;
    }

    default boolean verifyExternalOtp(String destination, String otpCode) {
        throw new UnsupportedOperationException(
                "Provider " + getProviderCode() + " does not use external OTP verification.");
    }
}
