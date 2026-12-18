package com.mobileshop.backend.util;

public final class ImeiValidator {

    private ImeiValidator() {
    }

    public static boolean is15Digits(String imei) {
        return imei != null && imei.matches("^[0-9]{15}$");
    }

    public static boolean isValidLuhn15(String imei) {
        if (!is15Digits(imei)) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 15; i++) {
            int digit = imei.charAt(i) - '0';
            if ((i % 2) == 1) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
        }
        return (sum % 10) == 0;
    }

    public static String from14DigitsWithCheckDigit(String first14Digits) {
        if (first14Digits == null || !first14Digits.matches("^[0-9]{14}$")) {
            throw new IllegalArgumentException("Chuỗi cơ sở sinh IMEI phải gồm đúng 14 chữ số.");
        }
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int digit = first14Digits.charAt(i) - '0';
            if ((i % 2) == 1) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
        }
        int checkDigit = (10 - (sum % 10)) % 10;
        return first14Digits + checkDigit;
    }
}
