package com.stationery.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ValidationUtilTest {

    @Test
    void testValidationRejectsNegativeValuesAndNormalizesRfid() {
        assertThrows(IllegalArgumentException.class,
                () -> ValidationUtil.parseNonNegativeInt("-1", "Stock"));
        assertThrows(IllegalArgumentException.class,
                () -> ValidationUtil.parseNonNegativeDecimal("-0.50", "Price"));
        assertThrows(IllegalArgumentException.class,
                () -> ValidationUtil.parsePositiveInt("0", "Quantity"));
        assertEquals("AB12CD34", ValidationUtil.normalizeOptionalRfid(" ab12cd34 "));
        assertEquals("947229F4", ValidationUtil.normalizeOptionalRfid("94 72 29 F4"));
        assertEquals("C169EE66", ValidationUtil.normalizeOptionalRfid(" c1 69 ee 66 "));
        assertNull(ValidationUtil.normalizeOptionalRfid("  "));
    }
}
