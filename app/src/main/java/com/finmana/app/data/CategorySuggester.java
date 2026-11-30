package com.finmana.app.data;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Suggests a category by comparing normalized notification keywords. */
public final class CategorySuggester {
    private static final double MINIMUM_OVERLAP = 0.60;

    /**
     * Returns the category from the newest sufficiently similar transaction.
     * The history must be ordered newest first for deterministic recency.
     */
    public String suggest(String sourcePackage, String rawNotification,
                          List<MoneyTransaction> history) {
        if (rawNotification == null || rawNotification.trim().isEmpty()) return null;
        Set<String> incoming = normalizedTokens(rawNotification);
        if (incoming.isEmpty()) return null;

        for (MoneyTransaction previous : history) {
            if (previous.deleted || !previous.sourcePackage.equals(sourcePackage)) continue;
            String category = previous.category == null ? "" : previous.category.trim();
            if (category.isEmpty() || "Chưa phân loại".equalsIgnoreCase(category)
                    || MoneyTransaction.SPLIT_CATEGORY.equals(category)) continue;
            Set<String> old = normalizedTokens(previous.rawNotification);
            if (old.isEmpty()) continue;
            int shared = 0;
            for (String token : incoming) {
                if (old.contains(token)) shared++;
            }
            double overlap = (double) shared / Math.min(incoming.size(), old.size());
            if (overlap >= MINIMUM_OVERLAP) return category;
        }
        return null;
    }

    static Set<String> normalizedTokens(String text) {
        String normalized = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "")
            .toLowerCase(Locale.ROOT)
            // Dates, amounts and all other digits carry no counterparty identity.
            .replaceAll("\\d+", " ")
            .replaceAll("[^\\p{L}]+", " ");
        Set<String> tokens = new HashSet<>();
        for (String token : normalized.trim().split("\\s+")) {
            if (token.length() >= 2) tokens.add(token);
        }
        return tokens;
    }
}
