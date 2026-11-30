package com.finmana.app;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.util.Locale;

/** Shared Vietnamese currency formatting for every user-facing amount. */
public final class MoneyFormat {
    private static final Locale VIETNAMESE = new Locale("vi", "VN");

    private MoneyFormat() {}

    public static String group(long amount) {
        return NumberFormat.getNumberInstance(VIETNAMESE).format(amount);
    }

    public static String format(long amount) {
        return group(amount) + " ₫";
    }

    public static String signed(long amount, boolean income) {
        return (income ? "+" : "−") + format(Math.abs(amount));
    }

    /** Compact chart-axis values, for example 1,25tr or 850k. */
    public static String compact(long amount) {
        long absolute = Math.abs(amount);
        double divisor = 1;
        String suffix = "";
        if (absolute >= 1_000_000_000L) {
            divisor = 1_000_000_000d;
            suffix = "tỷ";
        } else if (absolute >= 1_000_000L) {
            divisor = 1_000_000d;
            suffix = "tr";
        } else if (absolute >= 1_000L) {
            divisor = 1_000d;
            suffix = "k";
        } else {
            return group(amount);
        }
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(VIETNAMESE);
        DecimalFormat format = new DecimalFormat("0.##", symbols);
        return format.format(amount / divisor) + suffix;
    }
}
