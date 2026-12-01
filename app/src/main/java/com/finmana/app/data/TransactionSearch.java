package com.finmana.app.data;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Accent-insensitive transaction search, including common Vietnamese amount notation. */
public final class TransactionSearch {
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

    private TransactionSearch() {}

    public static boolean matches(MoneyTransaction transaction, List<MoneyTransaction> parts,
                                  String query) {
        if (transaction == null) return false;
        String normalized = normalize(query);
        if (normalized.isEmpty()) return true;
        String amountDigits = amountDigits(normalized);

        if (matchesFields(transaction, normalized, true)
                || amountMatches(transaction.amount, amountDigits)) {
            return true;
        }
        if (!transaction.isSplitParent() || parts == null) return false;
        for (MoneyTransaction part : parts) {
            if (part == null || part.deleted) continue;
            if (matchesFields(part, normalized, false) || amountMatches(part.amount, amountDigits)) {
                return true;
            }
        }
        return false;
    }

    /** Lowercases text and removes Vietnamese accents, including converting đ/Đ to d. */
    public static String normalize(String value) {
        if (value == null) return "";
        String mapped = value.trim().replace('đ', 'd').replace('Đ', 'D')
            .toLowerCase(Locale.ROOT);
        return COMBINING_MARKS.matcher(Normalizer.normalize(mapped, Normalizer.Form.NFD))
            .replaceAll("");
    }

    private static boolean matchesFields(MoneyTransaction transaction, String query,
                                         boolean includeMetadata) {
        if (contains(transaction.note, query) || contains(transaction.category, query)) {
            return true;
        }
        if (!includeMetadata) return false;
        return contains(transaction.sourceName, query)
            || contains(transaction.debtParty, query)
            || contains(transaction.accountFrom, query)
            || contains(transaction.accountTo, query)
            || contains(transaction.rawNotification, query);
    }

    private static boolean contains(String value, String normalizedQuery) {
        return value != null && normalize(value).contains(normalizedQuery);
    }

    private static boolean amountMatches(long amount, String digits) {
        return digits != null && String.valueOf(amount).replace("-", "").contains(digits);
    }

    /** Returns null when the complete query is not an amount such as 50000, 50.000 or 50k. */
    private static String amountDigits(String query) {
        String compact = query.replace(" ", "").replace("\u00a0", "")
            .replace("\u202f", "");
        boolean thousands = compact.endsWith("k");
        String number = thousands ? compact.substring(0, compact.length() - 1) : compact;
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < number.length(); i++) {
            char character = number.charAt(i);
            if (Character.isDigit(character)) {
                digits.append(character);
            } else if (character != '.' && character != ',' && character != '\'') {
                return null;
            }
        }
        if (digits.length() == 0) return null;
        try {
            long value = Long.parseLong(digits.toString());
            if (thousands) value = Math.multiplyExact(value, 1000L);
            return String.valueOf(value);
        } catch (ArithmeticException | NumberFormatException ignored) {
            return null;
        }
    }
}
