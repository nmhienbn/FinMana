package com.finmana.app.data.importer;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Extracts the account owner's name from metadata above the statement header. */
public final class StatementOwnerExtractor {
    private static final String[] LABELS = {
        "ten tai khoan", "account name", "ten khach hang", "customer name",
        "khach hang", "customer", "chu tai khoan", "account holder"
    };

    private StatementOwnerExtractor() {
    }

    /** Returns normalized owner names found before {@code headerRow}. */
    public static Set<String> extract(List<List<String>> rows, int headerRow) {
        if (rows == null || headerRow <= 0) return Collections.emptySet();
        Set<String> names = new LinkedHashSet<>();
        int rowLimit = Math.min(headerRow, rows.size());
        for (int r = 0; r < rowLimit; r++) {
            List<String> row = rows.get(r);
            if (row == null) continue;
            for (int c = 0; c < row.size(); c++) {
                String cell = clean(row.get(c));
                if (!isOwnerLabel(cell)) continue;

                String value = "";
                int colon = cell.lastIndexOf(':');
                if (colon >= 0) {
                    String suffix = cell.substring(colon + 1).trim();
                    if (hasLetter(suffix)) value = suffix;
                }
                if (value.isEmpty()) value = nextNonEmpty(row, c + 1);
                if (!isValidName(value)) continue;
                names.add(TextNorm.norm(value));
            }
        }
        return names;
    }

    private static boolean isOwnerLabel(String cell) {
        String normalized = TextNorm.norm(cell);
        for (String label : LABELS) {
            if (normalized.contains(label)) return true;
        }
        return false;
    }

    private static String nextNonEmpty(List<String> row, int start) {
        for (int c = Math.max(0, start); c < row.size(); c++) {
            String value = clean(row.get(c));
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private static boolean isValidName(String raw) {
        String value = clean(raw);
        if (value.length() > 60) return false;
        String[] words = value.split(" ");
        if (words.length < 2 || words.length > 6) return false;
        for (String word : words) {
            for (int i = 0; i < word.length(); i++) {
                if (!Character.isLetter(word.charAt(i))) return false;
            }
        }
        return true;
    }

    private static boolean hasLetter(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isLetter(value.charAt(i))) return true;
        }
        return false;
    }

    private static String clean(String value) {
        return value == null ? "" : value.replace("_x000D_", " ")
            .replace('\r', ' ').replace('\n', ' ').replace('\u00A0', ' ')
            .trim().replaceAll("\\s+", " ");
    }
}
