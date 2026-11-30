package com.finmana.app.data;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Pure helpers for debt counterparty names, including legacy joined party fields. */
public final class DebtNames {
    private DebtNames() {}

    /** Trims a name and collapses all whitespace without changing its spelling. */
    public static String displayName(String value) {
        if (value == null) return "";
        return value.trim().replaceAll("\\s+", " ");
    }

    /** Lower-case, accent-insensitive form suitable for stable name comparisons. */
    public static String normalize(String value) {
        String display = displayName(value);
        if (display.isEmpty()) return "";
        String accentsRemoved = Normalizer.normalize(display, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "")
            .replace('\u0110', 'D')
            .replace('\u0111', 'd');
        return accentsRemoved.toLowerCase(Locale.ROOT);
    }

    /** Exact person equality after whitespace, case and Vietnamese accent normalization. */
    public static boolean samePerson(String first, String second) {
        String left = normalize(first);
        return !left.isEmpty() && left.equals(normalize(second));
    }

    /**
     * Matches either equal names or a contiguous sequence of complete words in either name.
     * Each comma/semicolon-separated legacy party name is considered independently.
     */
    public static boolean matchesCounterparty(String storedParty, String candidate) {
        String sought = normalize(candidate);
        if (sought.isEmpty()) return false;
        for (String storedName : splitPartyNames(storedParty)) {
            if (containsWords(normalize(storedName), sought)) return true;
        }
        return false;
    }

    /** Splits legacy comma/semicolon joined names and preserves each name's display spelling. */
    public static List<String> splitPartyNames(String joinedNames) {
        if (joinedNames == null || joinedNames.trim().isEmpty()) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        for (String part : joinedNames.split("[,;]")) {
            String name = displayName(part);
            if (!name.isEmpty()) result.add(name);
        }
        return result;
    }

    /** Returns all recent distinct parties; no input list is mutated. */
    public static List<String> recentSuggestions(List<MoneyTransaction> transactions) {
        return recentSuggestions(transactions, Integer.MAX_VALUE);
    }

    /**
     * Returns distinct display names ordered by the newest transaction in which each occurs.
     * The newest spelling wins when only case, accents or whitespace differ.
     */
    public static List<String> recentSuggestions(List<MoneyTransaction> transactions, int limit) {
        if (transactions == null || transactions.isEmpty() || limit <= 0) {
            return Collections.emptyList();
        }
        List<MoneyTransaction> ordered = new ArrayList<>();
        for (MoneyTransaction transaction : transactions) {
            if (transaction != null && !transaction.deleted) ordered.add(transaction);
        }
        ordered.sort(Comparator.comparingLong((MoneyTransaction tx) -> tx.occurredAt).reversed());

        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (MoneyTransaction transaction : ordered) {
            for (String name : splitPartyNames(transaction.debtParty)) {
                if (seen.add(normalize(name))) {
                    result.add(name);
                    if (result.size() == limit) return result;
                }
            }
        }
        return result;
    }

    private static boolean containsWords(String first, String second) {
        if (first.isEmpty() || second.isEmpty()) return false;
        List<String> left = Arrays.asList(first.split(" "));
        List<String> right = Arrays.asList(second.split(" "));
        if (Collections.indexOfSubList(left, right) >= 0
                || Collections.indexOfSubList(right, left) >= 0) {
            return true;
        }
        return false;
    }
}
