package com.finmana.app.google;

import com.finmana.app.data.MoneyTransaction;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Pure JVM helpers shared by the Sheets transport and its unit tests. */
public final class GoogleSheetsUtils {
    public static final long SHEETS_DAY_MILLIS = 86_400_000L;
    private static final LocalDateTime SHEETS_EPOCH = LocalDateTime.of(1899, 12, 30, 0, 0);

    private GoogleSheetsUtils() {}

    /** Converts a UTC timestamp to the local Sheets serial in the spreadsheet time zone. */
    public static double millisToDateSerial(long millis, String timeZone) {
        ZoneId zone = ZoneId.of(timeZone);
        LocalDateTime local = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone);
        return (double) Duration.between(SHEETS_EPOCH, local).toMillis() / SHEETS_DAY_MILLIS;
    }

    /** Converts a local Sheets serial to a UTC timestamp in the spreadsheet time zone. */
    public static long dateSerialToMillis(double serial, String timeZone) {
        ZoneId zone = ZoneId.of(timeZone);
        LocalDateTime local = SHEETS_EPOCH.plus(Duration.ofMillis(Math.round(serial * SHEETS_DAY_MILLIS)));
        return local.atZone(zone).toInstant().toEpochMilli();
    }

    /** UNFORMATTED_VALUE returns date/time cells as Numbers. */
    public static Long numberAsDateMillis(Object value, String timeZone) {
        if (!(value instanceof Number)) return null;
        double serial = ((Number) value).doubleValue();
        if (!Double.isFinite(serial)) return null;
        return dateSerialToMillis(serial, timeZone);
    }

    /** Parses numeric UNFORMATTED values first, then legacy formatted VND strings. */
    public static Long parseVndAmount(Object value) {
        if (value == null) return null;
        if (value instanceof Number) {
            double amount = ((Number) value).doubleValue();
            return Double.isFinite(amount) ? Math.round(amount) : null;
        }
        String text = value.toString().trim();
        if (text.isEmpty()) return null;

        boolean negative = text.startsWith("-") || (text.startsWith("(") && text.endsWith(")"));
        String cleaned = text.replaceAll("[^0-9,\\.]", "");
        if (cleaned.isEmpty()) return null;
        int lastComma = cleaned.lastIndexOf(',');
        int lastDot = cleaned.lastIndexOf('.');
        int decimalSeparator = -1;

        if (lastComma >= 0 && lastDot >= 0) {
            decimalSeparator = Math.max(lastComma, lastDot);
        } else {
            int separator = Math.max(lastComma, lastDot);
            if (separator >= 0) {
                char separatorChar = cleaned.charAt(separator);
                int occurrences = cleaned.length() - cleaned.replace(String.valueOf(separatorChar), "").length();
                int digitsAfter = cleaned.length() - separator - 1;
                // VND has no minor unit: one group of exactly three digits is a
                // thousands separator (100.000), not a decimal fraction.
                if (occurrences == 1 && digitsAfter != 3) decimalSeparator = separator;
            }
        }

        String normalized;
        if (decimalSeparator >= 0) {
            char decimal = cleaned.charAt(decimalSeparator);
            String integer = cleaned.substring(0, decimalSeparator).replaceAll("[,\\.]", "");
            String fraction = cleaned.substring(decimalSeparator + 1).replaceAll("[,\\.]", "");
            normalized = integer + "." + fraction;
        } else {
            normalized = cleaned.replaceAll("[,\\.]", "");
        }
        if (normalized.isEmpty() || normalized.equals(".")) return null;
        try {
            double amount = Double.parseDouble(normalized);
            if (!Double.isFinite(amount)) return null;
            return Math.round(negative ? -amount : amount);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Reads a split advance, including legacy boolean cells where TRUE meant the full part.
     * Numeric and formatted numeric cells retain their exact VND amount.
     */
    public static long parseAdvancedAmount(Object value, long partAmount) {
        long fullAmount = Math.max(0, partAmount);
        if (value instanceof Boolean) return (Boolean) value ? fullAmount : 0;
        String text = value == null ? "" : value.toString().trim();
        if (text.equalsIgnoreCase("true") || text.equalsIgnoreCase("yes")) return fullAmount;
        if (text.isEmpty() || text.equalsIgnoreCase("false") || text.equalsIgnoreCase("no")) return 0;
        Long amount = parseVndAmount(value);
        return amount == null ? 0 : Math.max(0, Math.min(amount, fullAmount));
    }

    /** A transport-independent representation used to build both CellData and ValueRange rows. */
    public static final class CellValue {
        public final boolean number;
        public final double numberValue;
        public final String stringValue;

        private CellValue(boolean number, double numberValue, String stringValue) {
            this.number = number;
            this.numberValue = numberValue;
            this.stringValue = stringValue;
        }

        public static CellValue number(double value) {
            return new CellValue(true, value, null);
        }

        public static CellValue text(String value) {
            return new CellValue(false, 0, value == null ? "" : value);
        }
    }

    /** One canonical transaction row builder for table append, typed update, and values fallback. */
    public static List<CellValue> buildCellDataRow(MoneyTransaction tx, String timeZone) {
        List<CellValue> row = new ArrayList<>(18);
        row.add(CellValue.number(millisToDateSerial(tx.occurredAt, timeZone)));
        row.add(CellValue.text(tx.type.name()));
        row.add(CellValue.number(tx.amount));
        row.add(CellValue.text(tx.category));
        row.add(CellValue.text(tx.note));
        row.add(CellValue.text(tx.sourceName));
        row.add(CellValue.text(tx.parser));
        row.add(CellValue.text(tx.sourcePackage));
        row.add(CellValue.text(tx.rawNotification));
        row.add(CellValue.text(tx.syncId));
        row.add(CellValue.number(tx.advancedAmount));
        row.add(CellValue.text(tx.debtParty));
        row.add(CellValue.text(tx.reimbursementForSyncId));
        row.add(CellValue.text(tx.internalTransfer ? "YES" : ""));
        row.add(CellValue.text(tx.accountFrom));
        row.add(CellValue.text(tx.accountTo));
        row.add(CellValue.text(transactionPurpose(tx)));
        row.add(CellValue.text(tx.debtKind));
        return row;
    }

    private static String transactionPurpose(MoneyTransaction tx) {
        if (tx.isSplitParent()) return "Tách khoản";
        if (tx.internalTransfer) return "Chuyển nội bộ";
        if (MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN.equals(tx.debtKind)) return "Cho vay";
        if (tx.isAdvance()) return "Chia bill / trả hộ";
        if (tx.isRepayment()) return tx.type == com.finmana.app.data.TransactionType.INCOME
            ? "Được trả nợ" : "Trả nợ";
        return "Thu/chi thông thường";
    }

    /**
     * Converts the planner's domain A:L values to typed Sheets cells. Column A
     * is still an epoch-millis value here; the transport writes it as a date serial.
     */
    public static List<CellValue> buildSplitCellDataRow(List<?> values, String timeZone) {
        if (values == null) throw new IllegalArgumentException("Split row values are required");
        List<CellValue> row = new ArrayList<>(SplitSheetPlanner.COLUMN_COUNT);
        row.add(CellValue.number(millisToDateSerial(number(values, 0).longValue(), timeZone)));
        row.add(CellValue.text(text(values, 1)));
        row.add(CellValue.number(number(values, 2).doubleValue()));
        row.add(CellValue.text(text(values, 3)));
        row.add(CellValue.text(text(values, 4)));
        row.add(CellValue.text(text(values, 5)));
        row.add(CellValue.text(text(values, 6)));
        row.add(CellValue.number(number(values, 7).doubleValue()));
        row.add(CellValue.number(parseAdvancedAmount(value(values, 8), number(values, 2).longValue())));
        row.add(CellValue.text(text(values, 9)));
        row.add(CellValue.text(text(values, 10)));
        row.add(CellValue.text(text(values, 11)));
        return row;
    }

    private static Object value(List<?> row, int column) {
        return column >= row.size() ? null : row.get(column);
    }

    private static Number number(List<?> row, int column) {
        Object value = value(row, column);
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException("Split column " + column + " must be numeric");
        }
        return (Number) value;
    }

    private static String text(List<?> row, int column) {
        Object value = value(row, column);
        return value == null ? "" : value.toString();
    }

    /** Zero-based, end-exclusive block of spreadsheet grid rows. */
    public static final class RowBlock {
        public final int startIndex;
        public final int endIndex;

        public RowBlock(int startIndex, int endIndex) {
            this.startIndex = startIndex;
            this.endIndex = endIndex;
        }

        public int size() {
            return endIndex - startIndex;
        }

        @Override
        public String toString() {
            return "[" + startIndex + "," + endIndex + ")";
        }
    }

    /**
     * Finds completely empty rows after the header and before the last data row.
     * Trailing empty table rows are not returned: shrinking the table range handles those.
     */
    public static List<RowBlock> findInternalEmptyRowBlocks(List<? extends List<?>> rows, int width) {
        int lastNonEmpty = -1;
        for (int r = 0; r < rows.size(); r++) {
            if (!isEmptyRow(rows.get(r), width)) lastNonEmpty = r;
        }
        if (lastNonEmpty <= 1) return Collections.emptyList();

        List<RowBlock> blocks = new ArrayList<>();
        int blockStart = -1;
        for (int r = 1; r < lastNonEmpty; r++) {
            if (isEmptyRow(rows.get(r), width)) {
                if (blockStart < 0) blockStart = r;
            } else if (blockStart >= 0) {
                blocks.add(new RowBlock(blockStart, r));
                blockStart = -1;
            }
        }
        if (blockStart >= 0) blocks.add(new RowBlock(blockStart, lastNonEmpty));
        return blocks;
    }

    private static boolean isEmptyRow(List<?> row, int width) {
        if (row == null) return true;
        for (int c = 0; c < width; c++) {
            if (c >= row.size()) continue;
            Object value = row.get(c);
            if (value != null && !value.toString().trim().isEmpty()) return false;
        }
        return true;
    }
}
