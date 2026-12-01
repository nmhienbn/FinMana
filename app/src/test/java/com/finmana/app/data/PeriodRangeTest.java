package com.finmana.app.data;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PeriodRangeTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Test
    public void weekAcrossMonthAndYearStartsMonday() {
        LocalDate newYear = LocalDate.of(2026, 1, 1);
        long expectedStart = millis(LocalDate.of(2025, 12, 29));
        long expectedEnd = millis(LocalDate.of(2026, 1, 5));

        assertEquals(expectedStart, PeriodRange.start(PeriodRange.Period.WEEK, newYear, ZONE));
        assertEquals(expectedEnd, PeriodRange.end(PeriodRange.Period.WEEK, newYear, ZONE));
        assertTrue(PeriodRange.contains(PeriodRange.Period.WEEK, newYear, ZONE, expectedStart));
        assertTrue(PeriodRange.contains(PeriodRange.Period.WEEK, newYear, ZONE,
            millis(LocalDate.of(2026, 1, 4))));
        assertFalse(PeriodRange.contains(PeriodRange.Period.WEEK, newYear, ZONE, expectedEnd));
    }

    @Test
    public void quarterUsesCalendarQuarterBoundaries() {
        LocalDate anchor = LocalDate.of(2026, 12, 15);

        assertEquals(millis(LocalDate.of(2026, 10, 1)),
            PeriodRange.start(PeriodRange.Period.QUARTER, anchor, ZONE));
        assertEquals(millis(LocalDate.of(2027, 1, 1)),
            PeriodRange.end(PeriodRange.Period.QUARTER, anchor, ZONE));
    }

    @Test
    public void yearIncludesLeapYearAndExcludesNextYear() {
        LocalDate anchor = LocalDate.of(2024, 2, 29);

        assertEquals(millis(LocalDate.of(2024, 1, 1)),
            PeriodRange.start(PeriodRange.Period.YEAR, anchor, ZONE));
        assertEquals(millis(LocalDate.of(2025, 1, 1)),
            PeriodRange.end(PeriodRange.Period.YEAR, anchor, ZONE));
    }

    @Test
    public void moveUsesWholeCalendarPeriods() {
        assertEquals(LocalDate.of(2026, 2, 28), PeriodRange.move(
            LocalDate.of(2026, 1, 31), PeriodRange.Period.MONTH, 1));
        assertEquals(LocalDate.of(2026, 8, 15), PeriodRange.move(
            LocalDate.of(2026, 5, 15), PeriodRange.Period.QUARTER, 1));
        assertEquals(LocalDate.of(2025, 12, 25), PeriodRange.move(
            LocalDate.of(2026, 1, 1), PeriodRange.Period.WEEK, -1));
        assertEquals(LocalDate.of(2025, 3, 1), PeriodRange.move(
            LocalDate.of(2026, 3, 1), PeriodRange.Period.YEAR, -1));
    }

    private static long millis(LocalDate date) {
        return date.atStartOfDay(ZONE).toInstant().toEpochMilli();
    }
}
