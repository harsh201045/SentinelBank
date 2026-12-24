package com.sentinelbank.banking.crypto;

/**
 * Hides most of a sensitive value before it leaves the service.
 * Employees see enough to confirm identity ("ends in 9012"), never the full number.
 */
public final class Masking {

    private Masking() {
    }

    /** 123456789012 -> XXXX-XXXX-9012 */
    public static String aadhaar(String aadhaar) {
        String digits = aadhaar == null ? "" : aadhaar.replaceAll("\\D", "");
        return digits.length() < 4 ? "XXXX-XXXX-XXXX" : "XXXX-XXXX-" + digits.substring(digits.length() - 4);
    }

    /** ABCDE1234F -> XXXXXX234F */
    public static String pan(String pan) {
        return lastVisible(pan, 4, 10);
    }

    /** 9876543210 -> XXXXXX3210 */
    public static String phone(String phone) {
        return lastVisible(phone, 4, 10);
    }

    /** meera.nair@example.com -> m***@example.com */
    public static String email(String email) {
        if (email == null || !email.contains("@") || email.startsWith("@")) {
            return "***";
        }
        int at = email.indexOf('@');
        return email.charAt(0) + "***" + email.substring(at);
    }

    private static String lastVisible(String value, int visible, int totalLength) {
        if (value == null || value.length() <= visible) {
            return "X".repeat(totalLength);
        }
        String tail = value.substring(value.length() - visible);
        return "X".repeat(Math.max(totalLength - visible, 0)) + tail;
    }
}
