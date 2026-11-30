package com.finmana.app.data;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;

public class SplitStripStateTest {
    @Test
    public void initialAutoFilledSecondPartStillRequiresFirstAmount() {
        SplitStripState state = SplitStripState.from(100_000, Arrays.asList(0L, 100_000L));
        assertEquals(SplitStripState.Kind.MISSING_AMOUNT, state.kind);
        assertEquals("Nhập số tiền cho Phần 1", state.message);
    }

    @Test
    public void emptySecondPartNamesTheCorrectPart() {
        SplitStripState state = SplitStripState.from(100_000, Arrays.asList(40_000L, null));
        assertEquals(SplitStripState.Kind.MISSING_AMOUNT, state.kind);
        assertEquals("Nhập số tiền cho Phần 2", state.message);
    }

    @Test
    public void reportsUnderOverAndComplete() {
        SplitStripState under = SplitStripState.from(100_000, Arrays.asList(30_000L, 40_000L));
        assertEquals(SplitStripState.Kind.UNDER_ALLOCATED, under.kind);
        assertEquals("Còn lại 30.000 ₫", under.message);

        SplitStripState over = SplitStripState.from(100_000, Arrays.asList(60_000L, 50_000L));
        assertEquals(SplitStripState.Kind.OVER_ALLOCATED, over.kind);
        assertEquals("Vượt 10.000 ₫", over.message);

        SplitStripState negativeAuto = SplitStripState.from(100_000,
            Arrays.asList(150_000L, -50_000L));
        assertEquals(SplitStripState.Kind.OVER_ALLOCATED, negativeAuto.kind);
        assertEquals("Vượt 50.000 ₫", negativeAuto.message);

        SplitStripState complete = SplitStripState.from(100_000, Arrays.asList(40_000L, 60_000L));
        assertEquals(SplitStripState.Kind.COMPLETE, complete.kind);
        assertEquals("Đã chia đủ ✓", complete.message);
    }

    @Test
    public void invalidPartCountCannotLookComplete() {
        SplitStripState state = SplitStripState.from(100_000, Arrays.asList(100_000L));
        assertEquals(SplitStripState.Kind.MISSING_AMOUNT, state.kind);
    }
}
