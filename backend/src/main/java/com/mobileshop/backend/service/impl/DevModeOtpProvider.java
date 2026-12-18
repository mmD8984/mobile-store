package com.mobileshop.backend.service.impl;

import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.service.OtpProvider;
import com.mobileshop.backend.util.OtpProviderUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Chiến lược gửi OTP dùng cho môi trường DEV/TEST (in mã OTP ra Console log).
 * Chặn tuyệt đối không cho phép chạy trên môi trường Production.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DevModeOtpProvider implements OtpProvider {

    private final Environment environment;

    @Override
    public String getProviderCode() {
        return OtpProviderUtils.MODE_DEV;
    }

    @Override
    public void sendOtp(String destination, String otpCode, String channel) {
        if (OtpProviderUtils.isProdProfile(environment)) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Lỗi bảo mật: Không được phép sử dụng DevModeOtpProvider (dev_mode) trên môi trường Production!");
        }

        log.info("==================================================");
        log.info(" [DEV MODE OTP PROVIDER]");
        log.info(" Kênh gửi   : {}", channel);
        log.info(" Người nhận : {}", destination);
        log.info(" MÃ OTP 6 SỐ: {} (Hiệu lực 5 phút)", otpCode);
        log.info("==================================================");
    }
}
