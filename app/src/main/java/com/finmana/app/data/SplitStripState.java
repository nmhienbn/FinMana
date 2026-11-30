package com.finmana.app.data;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

/** Pure presentation state for the allocation status strip in the split editor. */
public final class SplitStripState {
    public enum Kind { MISSING_AMOUNT, UNDER_ALLOCATED, OVER_ALLOCATED, COMPLETE }

    public final Kind kind;
    /** Legacy Vietnamese message retained for pure JVM callers and tests. */
    public final String message;
    public final long remaining;
    /** One-based part position for a missing amount, or zero when not applicable. */
    public final int missingPartPosition;
    /** Positive over-allocation shown by the allocation strip. */
    public final long excess;

    private SplitStripState(Kind kind, String message, long remaining) {
        this(kind, message, remaining, 0, 0);
    }

    private SplitStripState(Kind kind, String message, long remaining, int missingPartPosition) {
        this(kind, message, remaining, missingPartPosition, 0);
    }

    private SplitStripState(Kind kind, String message, long remaining, int missingPartPosition,
                            long excess) {
        this.kind = kind;
        this.message = message;
        this.remaining = remaining;
        this.missingPartPosition = missingPartPosition;
        this.excess = excess;
    }

    public static SplitStripState from(long total, List<Long> amounts) {
        if (amounts != null) {
            for (int i = 0; i < amounts.size(); i++) {
                Long amount = amounts.get(i);
                if (amount == null || amount == 0) {
                    return new SplitStripState(Kind.MISSING_AMOUNT,
                        "Nhập số tiền cho Phần " + (i + 1), 0, i + 1);
                }
            }
        }
        long remaining = SplitSupport.remaining(total, amounts);
        if (remaining > 0) {
            return new SplitStripState(Kind.UNDER_ALLOCATED,
                "Còn lại " + money(remaining), remaining);
        }
        if (remaining < 0 || SplitSupport.validate(total, amounts)
                == SplitSupport.ValidationError.OVER_ALLOCATED) {
            long positiveAllocated = 0;
            if (amounts != null) {
                for (Long amount : amounts) {
                    if (amount != null && amount > 0) positiveAllocated += amount;
                }
            }
            long excess = Math.max(Math.abs(remaining), Math.max(0, positiveAllocated - total));
            return new SplitStripState(Kind.OVER_ALLOCATED,
                "Vượt " + money(excess), remaining, 0, excess);
        }
        if (SplitSupport.validate(total, amounts) != null) {
            return new SplitStripState(Kind.MISSING_AMOUNT, "Kiểm tra các phần đã nhập", 0);
        }
        return new SplitStripState(Kind.COMPLETE, "Đã chia đủ ✓", 0);
    }

    private static String money(long amount) {
        return NumberFormat.getNumberInstance(new Locale("vi", "VN")).format(amount) + " ₫";
    }
}
