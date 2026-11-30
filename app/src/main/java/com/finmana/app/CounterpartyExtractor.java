package com.finmana.app;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Extracts a short counterparty name from the bank text already stored on a transaction. */
public final class CounterpartyExtractor {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern DEN = Pattern.compile("(?:^|\\|)\\s*DEN\\s*:\\s*([^|\\r\\n]+)", FLAGS);
    private static final Pattern MERCHANT = Pattern.compile(
        "_([\\p{L} ]{3,}?),\\s*tai\\s+\\p{L}", FLAGS);
    private static final Pattern ACCOUNT_FEE = Pattern.compile(
        "Nội dung giao dịch\\s*:\\s*(THU PHI QLTK(?:\\s+T\\d{2}/\\d{4})?)", FLAGS);
    private static final Pattern FROM = Pattern.compile(
        "(?:^|\\s)tu\\s+([^|\\r\\n]+)", FLAGS);
    private static final Pattern DESCRIPTION = Pattern.compile(
        "(?:^|\\|)\\s*ND\\s*:\\s*([^|\\r\\n]+)", FLAGS);

    private CounterpartyExtractor() {}

    /** Returns a display-ready title-cased name, or null when the bank supplied no useful name. */
    public static String extract(String rawNotification) {
        if (rawNotification == null || rawNotification.trim().isEmpty()) return null;
        Pattern[] patterns = {DEN, MERCHANT, ACCOUNT_FEE, FROM, DESCRIPTION};
        for (Pattern pattern : patterns) {
            Matcher matcher = pattern.matcher(rawNotification);
            if (!matcher.find()) continue;
            String value = clean(matcher.group(1));
            if (value != null) return titleCase(value);
        }
        return null;
    }

    private static String clean(String value) {
        if (value == null) return null;
        String result = value.trim();
        int transactionCode = result.indexOf(" -");
        if (transactionCode >= 0) result = result.substring(0, transactionCode);
        result = result.replaceAll("\\s+", " ").trim();
        if (result.length() > 32) {
            int lastSpace = result.lastIndexOf(' ', 32);
            result = result.substring(0, lastSpace > 0 ? lastSpace : 32).trim();
        }
        if (!result.matches(".*\\p{L}.*") || result.matches("(?iu).*POSRETAIL.*")) return null;
        return result.isEmpty() ? null : result;
    }

    private static String titleCase(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (String word : value.toLowerCase(Locale.ROOT).split(" ")) {
            if (word.isEmpty()) continue;
            if (result.length() > 0) result.append(' ');
            int first = word.offsetByCodePoints(0, 1);
            result.append(word.substring(0, first).toUpperCase(Locale.ROOT)).append(word.substring(first));
        }
        return result.toString();
    }
}
