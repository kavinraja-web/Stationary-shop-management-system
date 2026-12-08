package com.stationery.util;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/**
 * Reusable input validation helpers for forms and services.
 */
public final class ValidationUtil {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^[0-9+()\\-\\s]{7,20}$");
    private static final Pattern RFID_PATTERN = Pattern.compile("^[A-Za-z0-9:_-]{4,64}$");

    private ValidationUtil() {}

    public static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " is required.");
        }
        return value.trim();
    }

    public static BigDecimal parseNonNegativeDecimal(String raw, String fieldName) {
        requireNonBlank(raw, fieldName);
        try {
            BigDecimal val = new BigDecimal(raw.trim());
            if (val.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException(fieldName + " cannot be negative.");
            }
            return val;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldName + " must be a valid decimal number.");
        }
    }

    public static int parseNonNegativeInt(String raw, String fieldName) {
        requireNonBlank(raw, fieldName);
        try {
            int val = Integer.parseInt(raw.trim());
            if (val < 0) {
                throw new IllegalArgumentException(fieldName + " cannot be negative.");
            }
            return val;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldName + " must be a valid whole number.");
        }
    }

    public static int parsePositiveInt(String raw, String fieldName) {
        int val = parseNonNegativeInt(raw, fieldName);
        if (val <= 0) {
            throw new IllegalArgumentException(fieldName + " must be greater than zero.");
        }
        return val;
    }

    public static String validateEmail(String email) {
        String clean = requireNonBlank(email, "Email");
        if (!EMAIL_PATTERN.matcher(clean).matches()) {
            throw new IllegalArgumentException("Please enter a valid email address.");
        }
        return clean;
    }

    public static String validatePhone(String phone) {
        String clean = requireNonBlank(phone, "Phone");
        if (!PHONE_PATTERN.matcher(clean).matches()) {
            throw new IllegalArgumentException("Phone must be 7-20 characters (digits, +, -, spaces).");
        }
        return clean;
    }

    public static String normalizeOptionalRfid(String rfidUid) {
        if (rfidUid == null || rfidUid.isBlank()) {
            return null;
        }
        String clean = rfidUid.replaceAll("\\s+", "").toUpperCase();
        if (!RFID_PATTERN.matcher(clean).matches()) {
            throw new IllegalArgumentException("RFID UID must be 4-64 alphanumeric/colon/hyphen characters.");
        }
        return clean;
    }
}
