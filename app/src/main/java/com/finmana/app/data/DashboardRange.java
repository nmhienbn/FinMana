package com.finmana.app.data;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** Inclusive calendar-date ranges used by dashboard filtering and chart bucketing. */
public final class DashboardRange {
    public enum Bucket { HOUR, DAY, WEEK, MONTH, YEAR }

    public final LocalDate start;
    public final LocalDate end;

    private DashboardRange(LocalDate start, LocalDate end) {
        this.start = start;
        this.end = end;
    }

    public static DashboardRange inclusive(LocalDate start, LocalDate end) {
        Objects.requireNonNull(start);
        Objects.requireNonNull(end);
        if (end.isBefore(start)) throw new IllegalArgumentException("End must not precede start");
        return new DashboardRange(start, end);
    }

    public long startMillis(ZoneId zoneId) {
        return start.atStartOfDay(Objects.requireNonNull(zoneId)).toInstant().toEpochMilli();
    }

    /** Returns midnight after the inclusive end date. */
    public long endExclusiveMillis(ZoneId zoneId) {
        return end.plusDays(1).atStartOfDay(Objects.requireNonNull(zoneId)).toInstant().toEpochMilli();
    }

    /** Returns the immediately preceding range with exactly the same number of calendar days. */
    public DashboardRange previous() {
        return inclusive(start.minusDays(lengthInDays()), start.minusDays(1));
    }

    public Bucket customBucket() {
        long days = lengthInDays();
        if (days <= 31) return Bucket.DAY;
        if (days <= 92) return Bucket.WEEK;
        return Bucket.MONTH;
    }

    public Bucket allTimeBucket() {
        return lengthInDays() <= 1095 ? Bucket.MONTH : Bucket.YEAR;
    }

    private long lengthInDays() {
        return ChronoUnit.DAYS.between(start, end) + 1;
    }
}
