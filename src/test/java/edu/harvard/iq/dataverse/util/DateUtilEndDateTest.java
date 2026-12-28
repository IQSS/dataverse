package edu.harvard.iq.dataverse.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.text.SimpleDateFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DateUtilEndDateTest {

    @ParameterizedTest
    @CsvSource({
            "2026-11-30, 2026-11-30 23:59:59.999",
            "2026-12-31, 2026-12-31 23:59:59.999",
            "2026-11, 2026-11-30 23:59:59.999",
            "2028-02, 2028-02-29 23:59:59.999",
            "2026, 2026-12-31 23:59:59.999"
    })
    void end_date_is_the_end_of_the_period(String input, String expected) {
        assertEquals(expected, new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS").format(DateUtil.parseEndDate(input)));
    }

    @Test
    void end_date_is_before_the_next_period() {
        assertTrue(DateUtil.parseEndDate("2026-11-30").before(DateUtil.parseDate("2026-12-01")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"yesterday", "nov-2026"})
    void invalid_date_is_null(String input) {
        assertNull(DateUtil.parseEndDate(input));
    }
}
