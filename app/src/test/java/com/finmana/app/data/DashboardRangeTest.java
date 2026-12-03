package com.finmana.app.data;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DashboardRangeTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Test
    public void customRangeIncludesTheWholeEndDay() {
        DashboardRange range = DashboardRange.inclusive(
            LocalDate.of(2026, 1, 30), LocalDate.of(2026, 2, 2));

        assertEquals(millis(LocalDate.of(2026, 1, 30)), range.startMillis(ZONE));
        assertEquals(millis(LocalDate.of(2026, 2, 3)), range.endExclusiveMillis(ZONE));
        assertTrue(PeriodRange.contains(millis(LocalDate.of(2026, 2, 2)),
            range.startMillis(ZONE), range.endExclusiveMillis(ZONE)));
        assertTrue(PeriodRange.contains(range.endExclusiveMillis(ZONE) - 1,
            range.startMillis(ZONE), range.endExclusiveMillis(ZONE)));
        assertFalse(PeriodRange.contains(range.endExclusiveMillis(ZONE),
            range.startMillis(ZONE), range.endExclusiveMillis(ZONE)));
    }

    @Test
    public void previousRangeHasTheSameLengthAndEndsImmediatelyBefore() {
        DashboardRange previous = DashboardRange.inclusive(
            LocalDate.of(2024, 3, 1), LocalDate.of(2024, 3, 10)).previous();

        assertEquals(LocalDate.of(2024, 2, 20), previous.start);
        assertEquals(LocalDate.of(2024, 2, 29), previous.end);
        assertEquals(millis(LocalDate.of(2024, 3, 1)), previous.endExclusiveMillis(ZONE));
        assertEquals(10, java.time.temporal.ChronoUnit.DAYS.between(previous.start, previous.end) + 1);
    }

    @Test
    public void customBucketFollowsRangeLength() {
        assertEquals(DashboardRange.Bucket.DAY, bucketForCustomRange(1));
        assertEquals(DashboardRange.Bucket.DAY, bucketForCustomRange(31));
        assertEquals(DashboardRange.Bucket.WEEK, bucketForCustomRange(32));
        assertEquals(DashboardRange.Bucket.WEEK, bucketForCustomRange(92));
        assertEquals(DashboardRange.Bucket.MONTH, bucketForCustomRange(93));
    }

    @Test
    public void allTimeUsesMonthsOrYears() {
        LocalDate start = LocalDate.of(2020, 1, 1);
        assertEquals(DashboardRange.Bucket.MONTH,
            DashboardRange.inclusive(start, start.plusDays(1094)).allTimeBucket());
        assertEquals(DashboardRange.Bucket.YEAR,
            DashboardRange.inclusive(start, start.plusDays(1095)).allTimeBucket());
    }

    private static DashboardRange.Bucket bucketForCustomRange(int days) {
        LocalDate start = LocalDate.of(2026, 1, 1);
        return DashboardRange.inclusive(start, start.plusDays(days - 1L)).customBucket();
    }

    private static long millis(LocalDate date) {
        return date.atStartOfDay(ZONE).toInstant().toEpochMilli();
    }
}
