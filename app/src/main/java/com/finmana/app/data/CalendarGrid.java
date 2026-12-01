package com.finmana.app.data;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Pure calendar calculations used by the period picker. */
public final class CalendarGrid {
    public static final int WEEKS_PER_MONTH = 6;
    public static final int DAYS_PER_WEEK = 7;
    public static final int YEARS_PER_PAGE = 12;

    private CalendarGrid() {}

    /** Returns 42 dates covering six Monday-first rows for the supplied month. */
    public static List<LocalDate> monthDays(YearMonth month) {
        Objects.requireNonNull(month);
        LocalDate first = month.atDay(1);
        LocalDate gridStart = weekStart(first);
        List<LocalDate> days = new ArrayList<>(WEEKS_PER_MONTH * DAYS_PER_WEEK);
        for (int i = 0; i < WEEKS_PER_MONTH * DAYS_PER_WEEK; i++) {
            days.add(gridStart.plusDays(i));
        }
        return days;
    }

    public static LocalDate weekStart(LocalDate date) {
        Objects.requireNonNull(date);
        return date.minusDays(date.getDayOfWeek().getValue() - 1L);
    }

    public static LocalDate weekEnd(LocalDate date) {
        return weekStart(date).plusDays(DAYS_PER_WEEK - 1L);
    }

    /** Returns the one-based calendar quarter containing a one-based month. */
    public static int quarterOfMonth(int month) {
        if (month < 1 || month > 12) throw new IllegalArgumentException("month must be 1..12");
        return (month - 1) / 3 + 1;
    }

    public static Range rangeFor(PeriodRange.Period period, LocalDate anchor) {
        Objects.requireNonNull(period);
        Objects.requireNonNull(anchor);
        switch (period) {
            case DAY:
                return new Range(anchor, anchor);
            case WEEK:
                return new Range(weekStart(anchor), weekEnd(anchor));
            case MONTH:
                YearMonth month = YearMonth.from(anchor);
                return monthRange(month);
            case QUARTER:
                int quarter = quarterOfMonth(anchor.getMonthValue());
                return quarterRange(anchor.getYear(), quarter);
            case YEAR:
            default:
                return yearRange(anchor.getYear());
        }
    }

    public static Range monthRange(YearMonth month) {
        Objects.requireNonNull(month);
        return new Range(month.atDay(1), month.atEndOfMonth());
    }

    public static Range quarterRange(int year, int quarter) {
        if (quarter < 1 || quarter > 4) throw new IllegalArgumentException("quarter must be 1..4");
        LocalDate start = LocalDate.of(year, (quarter - 1) * 3 + 1, 1);
        return new Range(start, start.plusMonths(3).minusDays(1));
    }

    public static Range yearRange(int year) {
        return new Range(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
    }

    /** Normalises two inclusive endpoints so that start never follows end. */
    public static Range normalizeRange(LocalDate first, LocalDate second) {
        Objects.requireNonNull(first);
        Objects.requireNonNull(second);
        return second.isBefore(first) ? new Range(second, first) : new Range(first, second);
    }

    /** The twelve-year page ends on the supplied year, for example 2015-2026. */
    public static int yearPageStart(int year) {
        return year - YEARS_PER_PAGE + 1;
    }

    /** Zero-padded month value used by localized picker titles. */
    public static String twoDigitMonth(YearMonth month) {
        Objects.requireNonNull(month);
        return String.format(Locale.ROOT, "%02d", month.getMonthValue());
    }

    public static final class Range {
        public final LocalDate start;
        public final LocalDate end;

        public Range(LocalDate start, LocalDate end) {
            this.start = Objects.requireNonNull(start);
            this.end = Objects.requireNonNull(end);
        }
    }
}
