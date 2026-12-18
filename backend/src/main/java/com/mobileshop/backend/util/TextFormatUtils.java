package com.mobileshop.backend.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Tiện ích định dạng tiền tệ VNĐ, escape HTML an toàn và che thông tin nhạy cảm (SĐT, Email).
 */
public final class TextFormatUtils {

    private TextFormatUtils() {
    }

    public static String formatVnd(BigDecimal val) {
        if (val == null) {
            return "0";
        }
        return formatVnd(val.setScale(0, RoundingMode.HALF_UP).longValue());
    }

    public static String formatVnd(long val) {
        return String.format(Locale.US, "%,d", val).replace(',', '.');
    }

    public static String escapeHtml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.length() < 6) {
            return "***";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 3);
    }

    public static String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return "***";
        }
        int at = email.indexOf('@');
        String prefix = email.substring(0, Math.min(2, at));
        return prefix + "***" + email.substring(at);
    }
}
