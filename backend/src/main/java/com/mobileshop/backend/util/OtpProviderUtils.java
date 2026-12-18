package com.mobileshop.backend.util;

import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.service.OtpProvider;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;

import java.util.Arrays;
import java.util.List;

/**
 * Tiện ích kiểm tra và phân giải chế độ OTP hợp lệ (chỉ chấp nhận dev_mode hoặc TWILIO_VERIFY).
 */
public final class OtpProviderUtils {

    public static final String MODE_DEV = "dev_mode";
    public static final String MODE_TWILIO_VERIFY = "TWILIO_VERIFY";
    public static final String EXTERNAL_OTP_HASH_PREFIX = "EXT:";

    private OtpProviderUtils() {
    }

    public static boolean isProdProfile(Environment environment) {
        return environment != null && Arrays.asList(environment.getActiveProfiles()).contains("prod");
    }

    public static String resolveValidatedMode(String rawConfiguredMode, Environment environment) {
        String targetCode = rawConfiguredMode != null ? rawConfiguredMode.trim() : "";
        if (targetCode.isEmpty()) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "OTP_PROVIDER_NOT_CONFIGURED",
                    "Chưa cấu hình LOGIN_OTP_PROVIDER (otp.login-provider). Chỉ chấp nhận chính xác: dev_mode hoặc TWILIO_VERIFY.");
        }
        if (!MODE_DEV.equals(targetCode) && !MODE_TWILIO_VERIFY.equals(targetCode)) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "INVALID_OTP_PROVIDER",
                    "Cấu hình LOGIN_OTP_PROVIDER không hợp lệ ('" + targetCode + "'). Chỉ chấp nhận chính xác: dev_mode hoặc TWILIO_VERIFY.");
        }
        if (isProdProfile(environment) && MODE_DEV.equals(targetCode)) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "OTP_PROVIDER_FORBIDDEN_IN_PROD",
                    "Chặn bảo mật: Môi trường Production không cho phép dev_mode, bắt buộc sử dụng TWILIO_VERIFY!");
        }
        return targetCode;
    }

    public static OtpProvider resolveSmsProvider(
            List<OtpProvider> otpProviders,
            Environment environment,
            String rawConfiguredMode
    ) {
        String targetCode = resolveValidatedMode(rawConfiguredMode, environment);
        return otpProviders.stream()
                .filter(p -> targetCode.equals(p.getProviderCode()))
                .findFirst()
                .orElseThrow(() -> new AppException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "OTP_PROVIDER_NOT_FOUND",
                        "Không tìm thấy cấu hình OtpProvider: " + targetCode));
    }

    public static OtpProvider resolveExternalProviderByCode(List<OtpProvider> otpProviders, String extProviderCode) {
        return otpProviders.stream()
                .filter(p -> p.getProviderCode().equalsIgnoreCase(extProviderCode))
                .findFirst()
                .orElseThrow(() -> new AppException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "OTP_PROVIDER_NOT_FOUND",
                        "Không tìm thấy cấu hình OtpProvider xác minh ngoài: " + extProviderCode));
    }
}
