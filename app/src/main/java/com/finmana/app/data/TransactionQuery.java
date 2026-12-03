package com.finmana.app.data;

import androidx.annotation.Nullable;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Immutable navigation request for opening the transactions list with a filter and period. */
public final class TransactionQuery implements Serializable {
    private static final long serialVersionUID = 1L;

    public enum PeriodMode { PERIOD, ALL, CUSTOM }

    public final PeriodMode periodMode;
    @Nullable public final PeriodRange.Period period;
    @Nullable public final LocalDate anchor;
    @Nullable public final LocalDate customStart;
    @Nullable public final LocalDate customEnd;
    @Nullable public final String category;
    @Nullable public final TransactionType type;
    @Nullable public final String debtPerson;

    private TransactionQuery(PeriodMode periodMode, @Nullable PeriodRange.Period period,
                             @Nullable LocalDate anchor, @Nullable LocalDate customStart,
                             @Nullable LocalDate customEnd, @Nullable String category,
                             @Nullable TransactionType type, @Nullable String debtPerson) {
        this.periodMode = periodMode;
        this.period = period;
        this.anchor = anchor;
        this.customStart = customStart;
        this.customEnd = customEnd;
        this.category = clean(category);
        this.type = type;
        this.debtPerson = clean(debtPerson);
    }

    public static TransactionQuery allTime() {
        return new TransactionQuery(PeriodMode.ALL, null, null, null, null,
            null, null, null);
    }

    public static TransactionQuery forPeriod(PeriodRange.Period period, @Nullable LocalDate anchor) {
        return new TransactionQuery(PeriodMode.PERIOD, period, anchor, null, null,
            null, null, null);
    }

    public static TransactionQuery forCustomRange(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) throw new IllegalArgumentException("End must not precede start");
        return new TransactionQuery(PeriodMode.CUSTOM, null, null, start, end,
            null, null, null);
    }

    /** Converts an existing millisecond range, retaining all-time as a distinct mode. */
    public static TransactionQuery forEpochRange(long startInclusive, long endExclusive,
                                                 ZoneId zone) {
        if (startInclusive == Long.MIN_VALUE && endExclusive == Long.MAX_VALUE) return allTime();
        if (endExclusive <= startInclusive) {
            throw new IllegalArgumentException("Range must have a positive duration");
        }
        LocalDate start = Instant.ofEpochMilli(startInclusive).atZone(zone).toLocalDate();
        LocalDate end = Instant.ofEpochMilli(endExclusive - 1L).atZone(zone).toLocalDate();
        return forCustomRange(start, end);
    }

    public TransactionQuery withCategory(@Nullable String value) {
        return copy(value, type, debtPerson);
    }

    public TransactionQuery withType(@Nullable TransactionType value) {
        return copy(category, value, debtPerson);
    }

    public TransactionQuery withDebtPerson(@Nullable String value) {
        return copy(category, type, value);
    }

    private TransactionQuery copy(@Nullable String newCategory, @Nullable TransactionType newType,
                                  @Nullable String newDebtPerson) {
        return new TransactionQuery(periodMode, period, anchor, customStart, customEnd,
            newCategory, newType, newDebtPerson);
    }

    @Nullable
    private static String clean(@Nullable String value) {
        if (value == null) return null;
        String cleaned = value.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }
}
