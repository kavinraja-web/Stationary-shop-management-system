package com.stationery.util;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Formatting helpers for currency, dates, and reference numbers.
 */
public final class FormatUtil {

    private static final DecimalFormat MONEY_FMT = new DecimalFormat("#,##0.00");
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter COMPACT_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private FormatUtil() {}

    public static String money(BigDecimal amount) {
        if (amount == null) {
            return "0.00";
        }
        return MONEY_FMT.format(amount);
    }

    public static String dateTime(LocalDateTime dt) {
        if (dt == null) {
            return "-";
        }
        return DATE_TIME_FMT.format(dt);
    }

    public static String generateInvoiceNumber() {
        int rand = ThreadLocalRandom.current().nextInt(1000, 9999);
        return "INV-" + COMPACT_DATE_FMT.format(LocalDateTime.now()) + "-" + rand;
    }
}
