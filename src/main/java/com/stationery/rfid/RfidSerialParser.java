package com.stationery.rfid;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Parses serial lines emitted by the ESP32 + RC522 firmware.
 * Accepts lines formatted as {@code RFID: C169EE66}, {@code UID: C169EE66}, or clean hex UIDs,
 * while ignoring ESP32 bootloader messages and diagnostic status lines.
 */
public final class RfidSerialParser {

    private static final Pattern PURE_HEX_UID = Pattern.compile("^[0-9A-Fa-f]{8,20}$");
    private static final Pattern LABELED_HEX_UID = Pattern.compile("(?i)^(?:RFID|.*UID[^:]*)\\s*:\\s*([0-9A-Fa-f:\\-\\s]{8,48})$");

    private RfidSerialParser() {}

    /**
     * Extracts a normalized uppercase RFID UID from a raw serial line, if present.
     * Accepts {@code RFID: C169EE66}, {@code Card UID: 94 72 29 F4}, {@code UID tag : ...},
     * or bare hex UIDs like {@code 94 72 29 F4}, while ignoring ESP32 boot/diagnostic output.
     *
     * @param rawLine line read from USB serial (newline already stripped or present)
     * @return extracted UID string, or empty if the line is blank/status/noise
     */
    public static Optional<String> parseLine(String rawLine) {
        if (rawLine == null) {
            return Optional.empty();
        }
        String trimmed = stripControlChars(rawLine).trim();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }

        String upper = trimmed.toUpperCase();
        // Ignore diagnostic lines like "STATUS: ESP32_RFID_READY" or bootloader text
        if (upper.startsWith("STATUS:") || upper.startsWith("INFO:") || upper.startsWith("ERROR:")) {
            return Optional.empty();
        }

        if (upper.startsWith("RFID:")) {
            String candidate = cleanHexToken(trimmed.substring("RFID:".length()));
            return candidate.isEmpty() ? Optional.empty() : Optional.of(candidate.toUpperCase());
        }
        if (upper.startsWith("UID:")) {
            String candidate = cleanHexToken(trimmed.substring("UID:".length()));
            return candidate.isEmpty() ? Optional.empty() : Optional.of(candidate.toUpperCase());
        }

        var labeled = LABELED_HEX_UID.matcher(trimmed);
        if (labeled.matches()) {
            String candidate = cleanHexToken(labeled.group(1));
            if (PURE_HEX_UID.matcher(candidate).matches()) {
                return Optional.of(candidate.toUpperCase());
            }
        }

        String compact = cleanHexToken(trimmed);
        if (PURE_HEX_UID.matcher(compact).matches()) {
            return Optional.of(compact.toUpperCase());
        }
        return Optional.empty();
    }

    private static String cleanHexToken(String s) {
        return s.replaceAll("[\\s:-]+", "");
    }

    private static String stripControlChars(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x20 && c != 0x7F) {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
