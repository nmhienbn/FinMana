package com.finmana.app.data;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;

/** Calendar period boundaries shared by the overview and transaction screens. */
public final class PeriodRange {
    public enum Period { DAY, WEEK, MONTH, QUARTER, YEAR }

    private PeriodRange() {}

    /** Returns the inclusive period start as epoch milliseconds in {@code zoneId}. */
    public static long start(Period period, LocalDate anchor, ZoneId zoneId) {
        return startDate(period, anchor).atStartOfDay(Objects.requireNonNull(zoneId))
            .toInstant().toEpochMilli();
    }

    /** Returns the exclusive period end as epoch milliseconds in {@code zoneId}. */
    public static long end(Period period, LocalDate anchor, ZoneId zoneId) {
        LocalDate start = startDate(period, anchor);
        LocalDate nextStart = move(start, period, 1);
        return nextStart.atStartOfDay(Objects.requireNonNull(zoneId))
            .toInstant().toEpochMilli();
    }

    /** Moves an anchor by whole calendar periods without converting it to a timestamp. */
    public static LocalDate move(LocalDate anchor, Period period, int delta) {
        Objects.requireNonNull(anchor);
        Objects.requireNonNull(period);
        switch (period) {
            case DAY: return anchor.plusDays(delta);
            case WEEK: return anchor.plusWeeks(delta);
            case MONTH: return anchor.plusMonths(delta);
            case QUARTER: return anchor.plusMonths(3L * delta);
            default: return anchor.plusYears(delta);
        }
    }

    /** Tests a timestamp against the period's start-inclusive/end-exclusive range. */
    public static boolean contains(Period period, LocalDate anchor, ZoneId zoneId,
                                   long epochMillis) {
        return contains(epochMillis, start(period, anchor, zoneId), end(period, anchor, zoneId));
    }

    public static boolean contains(long epochMillis, long startInclusive, long endExclusive) {
        return epochMillis >= startInclusive && epochMillis < endExclusive;
    }

    private static LocalDate startDate(Period period, LocalDate anchor) {
        Objects.requireNonNull(period);
        Objects.requireNonNull(anchor);
        switch (period) {
            case DAY: return anchor;
            case WEEK: return anchor.minusDays(anchor.getDayOfWeek().getValue() - 1L);
            case MONTH: return anchor.withDayOfMonth(1);
            case QUARTER:
                return anchor.withMonth(((anchor.getMonthValue() - 1) / 3) * 3 + 1)
                    .withDayOfMonth(1);
            default: return anchor.withDayOfYear(1);
        }
    }
}
