package com.finmana.app.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Pure name and alias transformations shared by person edits and their tests. */
public final class PersonRenamePlanner {
    private PersonRenamePlanner() {}

    /** Trims a display name and collapses whitespace without changing accents or case. */
    public static String cleanName(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ");
    }

    /** Matches the v2 person key: whitespace normalized and case-insensitive, accents retained. */
    public static String normalizedNameKey(String value) {
        return cleanName(value).toLowerCase(Locale.ROOT);
    }

    public static boolean sameName(String first, String second) {
        String left = normalizedNameKey(first);
        return !left.isEmpty() && left.equals(normalizedNameKey(second));
    }

    /**
     * Rewrites only a whole legacy debtParty label. In particular, a name inside a comma- or
     * semicolon-joined group is deliberately left untouched.
     */
    public static String rewrittenParty(String currentLabel, String oldName, String newName) {
        return sameName(currentLabel, oldName) ? cleanName(newName) : currentLabel;
    }

    /** Parses newline-delimited aliases and removes blanks and case-insensitive duplicates. */
    public static List<String> parseAliases(String stored) {
        if (stored == null || stored.trim().isEmpty()) return new ArrayList<>();
        return cleanAliases(java.util.Arrays.asList(stored.split("\\r\\n|\\r|\\n")));
    }

    public static List<String> cleanAliases(Iterable<String> values) {
        List<String> result = new ArrayList<>();
        if (values == null) return result;
        for (String value : values) {
            String alias = cleanName(value);
            if (alias.isEmpty() || containsName(result, alias)) continue;
            result.add(alias);
        }
        return result;
    }

    public static boolean containsName(Iterable<String> values, String sought) {
        if (values == null) return false;
        for (String value : values) {
            if (sameName(value, sought)) return true;
        }
        return false;
    }

    public static String joinAliases(Iterable<String> values) {
        return String.join("\n", cleanAliases(values));
    }
}
