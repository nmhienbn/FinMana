package com.finmana.app.data;

import org.junit.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CalendarGridTest {
    @Test
    public void monthGridHasSixMondayFirstRows() {
        List<LocalDate> days = CalendarGrid.monthDays(YearMonth.of(2026, 9));

        assertEquals(42, days.size());
        assertEquals(LocalDate.of(2026, 8, 31), days.get(0));
        assertEquals(LocalDate.of(2026, 10, 11), days.get(41));
        assertEquals(DayOfWeek.MONDAY, days.get(0).getDayOfWeek());
        assertEquals(DayOfWeek.SUNDAY, days.get(6).getDayOfWeek());
    }

    @Test
    public void leapFebruaryStillHasFixedGrid() {
        List<LocalDate> days = CalendarGrid.monthDays(YearMonth.of(2024, 2));

        assertEquals(42, days.size());
        assertTrue(days.contains(LocalDate.of(2024, 2, 29)));
    }

    @Test
    public void weekAcrossYearUsesMondayAndSunday() {
        LocalDate date = LocalDate.of(2026, 1, 1);

        assertEquals(LocalDate.of(2025, 12, 29), CalendarGrid.weekStart(date));
        assertEquals(LocalDate.of(2026, 1, 4), CalendarGrid.weekEnd(date));
    }

    @Test
    public void quarterAndPeriodRangesUseCalendarBoundaries() {
        assertEquals(1, CalendarGrid.quarterOfMonth(1));
        assertEquals(2, CalendarGrid.quarterOfMonth(4));
        assertEquals(4, CalendarGrid.quarterOfMonth(12));

        CalendarGrid.Range quarter = CalendarGrid.rangeFor(PeriodRange.Period.QUARTER,
            LocalDate.of(2026, 12, 15));
        assertEquals(LocalDate.of(2026, 10, 1), quarter.start);
        assertEquals(LocalDate.of(2026, 12, 31), quarter.end);
    }

    @Test
    public void reversedCustomRangeIsNormalized() {
        CalendarGrid.Range range = CalendarGrid.normalizeRange(
            LocalDate.of(2026, 12, 1), LocalDate.of(2026, 9, 1));

        assertEquals(LocalDate.of(2026, 9, 1), range.start);
        assertEquals(LocalDate.of(2026, 12, 1), range.end);
    }

    @Test
    public void yearAndMonthTitleInputsAreStable() {
        assertEquals(2015, CalendarGrid.yearPageStart(2026));
        assertEquals("09", CalendarGrid.twoDigitMonth(YearMonth.of(2026, 9)));
        assertEquals(2019, CalendarGrid.yearPageStart(2030));
    }
}
