package com.finmana.app.data.importer;

import com.finmana.app.data.TransactionType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Converts rows described by a {@link StatementLayout} into normalized entries. */
public final class StatementRowParser {
    private static final long MILLIS_PER_DAY = 86_400_000L;
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);
    private static final DateTimeFormatter SLASH_DATE = dateFormatter("dd/MM/uuuu");
    private static final DateTimeFormatter DASH_DATE = dateFormatter("dd-MM-uuuu");
    private static final DateTimeFormatter ISO_DATE = dateFormatter("uuuu-MM-dd");

    private StatementRowParser() {
    }

    public static List<StatementEntry> parse(List<List<String>> rows, StatementLayout layout,
                                              ZoneId zoneId) {
        if (rows == null || layout == null || layout.dateCol < 0) {
            return Collections.emptyList();
        }
        ZoneId zone = zoneId == null ? ZoneId.systemDefault() : zoneId;
        List<StatementEntry> entries = new ArrayList<>();
        for (int i = Math.max(0, layout.dataStartRow); i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (isTerminalRow(row)) break;

            Long occurredAt = parseDate(cell(row, layout.dateCol), zone);
            if (occurredAt == null) continue;

            TransactionType type;
            long amount;
            if (layout.debitCol >= 0 && layout.creditCol >= 0) {
                Long debit = parseAmount(cell(row, layout.debitCol));
                Long credit = parseAmount(cell(row, layout.creditCol));
                if (debit != null && debit > 0) {
                    type = TransactionType.EXPENSE;
                    amount = debit;
                } else if (credit != null && credit > 0) {
                    type = TransactionType.INCOME;
                    amount = credit;
                } else {
                    continue;
                }
            } else if (layout.amountCol >= 0) {
                Long signedAmount = parseAmount(cell(row, layout.amountCol));
                if (signedAmount == null || signedAmount == 0
                        || signedAmount == Long.MIN_VALUE) {
                    continue;
                }
                type = signedAmount < 0 ? TransactionType.EXPENSE : TransactionType.INCOME;
                amount = Math.abs(signedAmount);
            } else {
                continue;
            }
            if (amount <= 0) continue;

            StatementEntry entry = new StatementEntry();
            entry.occurredAt = occurredAt;
            entry.type = type;
            entry.amount = amount;
            entry.description = cleanDisplay(cell(row, layout.descriptionCol));
            entry.counterparty = cleanDisplay(cell(row, layout.counterpartyCol));
            entry.counterpartyBank = cleanDisplay(cell(row, layout.counterpartyBankCol));
            entry.reference = cell(row, layout.referenceCol).trim();
            if (entry.reference.isEmpty()) {
                entry.reference = shortHash(entry.occurredAt + "|" + entry.amount + "|"
                    + entry.description);
            }
            entries.add(entry);
        }
        return entries;
    }

    private static DateTimeFormatter dateFormatter(String datePattern) {
        return new DateTimeFormatterBuilder()
            .appendPattern(datePattern)
            .optionalStart().appendPattern(" HH:mm")
            .optionalStart().appendPattern(":ss").optionalEnd()
            .optionalEnd()
            .toFormatter(Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    }

    private static Long parseDate(String raw, ZoneId zone) {
        String value = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (value.isEmpty()) return null;
        DateTimeFormatter[] formats = {SLASH_DATE, DASH_DATE, ISO_DATE};
        for (DateTimeFormatter format : formats) {
            try {
                return LocalDateTime.parse(value, format).atZone(zone).toInstant().toEpochMilli();
            } catch (DateTimeParseException ignored) {
                try {
                    return LocalDate.parse(value, format).atStartOfDay(zone).toInstant().toEpochMilli();
                } catch (DateTimeParseException alsoIgnored) {
                    // Try the next representation.
                }
            }
        }
        return parseExcelDate(value, zone);
    }

    private static Long parseExcelDate(String value, ZoneId zone) {
        try {
            BigDecimal serial = new BigDecimal(value);
            if (serial.signum() < 0 || serial.compareTo(BigDecimal.valueOf(2_958_465)) > 0) {
                return null;
            }
            BigDecimal[] parts = serial.divideAndRemainder(BigDecimal.ONE);
            long days = parts[0].longValueExact();
            long millis = parts[1].multiply(BigDecimal.valueOf(MILLIS_PER_DAY))
                .setScale(0, RoundingMode.HALF_UP).longValueExact();
            long epoch = EXCEL_EPOCH.plusDays(days).atStartOfDay(zone).toInstant().toEpochMilli();
            return Math.addExact(epoch, millis);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Parses statement amounts as VND, without multiplying decimal fractions. */
    private static Long parseAmount(String raw) {
        if (raw == null) return null;
        String value = raw.trim();
        if (value.isEmpty()) return null;
        boolean parentheses = value.startsWith("(") && value.endsWith(")");
        value = value.replaceAll("[\\s\\u00A0]", "")
            .replaceAll("[^0-9,.\\-]", "");
        if (value.isEmpty()) return null;
        boolean negative = parentheses || value.startsWith("-");

        int commaCount = count(value, ',');
        int dotCount = count(value, '.');
        String normalized;
        if (commaCount > 0 && dotCount > 0) {
            int lastComma = value.lastIndexOf(',');
            int lastDot = value.lastIndexOf('.');
            char decimal = lastComma > lastDot ? ',' : '.';
            char grouping = decimal == ',' ? '.' : ',';
            normalized = value.replace(String.valueOf(grouping), "");
            normalized = normalized.substring(0, normalized.lastIndexOf(decimal)) + "."
                + normalized.substring(normalized.lastIndexOf(decimal) + 1);
        } else if (commaCount > 0 || dotCount > 0) {
            char separator = commaCount > 0 ? ',' : '.';
            int occurrences = Math.max(commaCount, dotCount);
            int separatorAt = value.lastIndexOf(separator);
            boolean thousands = occurrences > 1
                || value.substring(separatorAt + 1).length() == 3;
            normalized = thousands ? value.replace(String.valueOf(separator), "")
                : value.substring(0, separatorAt) + "." + value.substring(separatorAt + 1);
        } else {
            normalized = value;
        }

        try {
            BigDecimal decimal = new BigDecimal(normalized);
            if (negative && decimal.signum() > 0) decimal = decimal.negate();
            return decimal.setScale(0, RoundingMode.HALF_UP).longValueExact();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static int count(String value, char wanted) {
        int count = 0;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) == wanted) count++;
        }
        return count;
    }

    private static boolean isTerminalRow(List<String> row) {
        if (row == null) return false;
        for (String cell : row) {
            String normalized = TextNorm.norm(cell);
            if (normalized.isEmpty()) continue;
            return normalized.startsWith("tong") || normalized.startsWith("total")
                || normalized.startsWith("so du cuoi") || normalized.startsWith("closing balance");
        }
        return false;
    }

    private static String cleanDisplay(String value) {
        if (value == null) return "";
        return value.replace("_x000D_", " ")
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace('\u00A0', ' ')
            .trim().replaceAll("\\s+", " ");
    }

    private static String shortHash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                int unsigned = digest[i] & 0xff;
                if (unsigned < 16) hex.append('0');
                hex.append(Integer.toHexString(unsigned));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String cell(List<String> row, int column) {
        if (row == null || column < 0 || column >= row.size()) return "";
        String value = row.get(column);
        return value == null ? "" : value;
    }
}
