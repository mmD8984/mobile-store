package com.mobileshop.backend.util;

import com.mobileshop.backend.exception.AppException;
import org.springframework.http.HttpStatus;

import java.util.regex.Pattern;

public final class PhoneNumberUtils {

    private static final Pattern VIETNAM_MOBILE_PATTERN =
            Pattern.compile("^0(3[2-9]|5[25689]|7[06-9]|8[1-9]|9[0-9])[0-9]{7}$");

    private PhoneNumberUtils() {
    }

    public static String normalizeVietnamMobile(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_PHONE_NUMBER",
                    "Số điện thoại không được để trống.");
        }

        String cleaned = rawPhone.trim().replaceAll("[\\s\\-.()]+", "");
        if (cleaned.startsWith("+84")) {
            cleaned = "0" + cleaned.substring(3);
        } else if (cleaned.startsWith("84") && cleaned.length() == 11) {
            cleaned = "0" + cleaned.substring(2);
        }

        if (!VIETNAM_MOBILE_PATTERN.matcher(cleaned).matches()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_PHONE_NUMBER",
                    "Số điện thoại Việt Nam không hợp lệ. Vui lòng nhập số di động 10 chữ số (đầu số 03, 05, 07, 08 hoặc 09).");
        }
        return cleaned;
    }

    public static String toVietnamE164Format(String rawPhone) {
        String normalizedLocal = normalizeVietnamMobile(rawPhone);
        return "+84" + normalizedLocal.substring(1);
    }
}
