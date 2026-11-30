package com.finmana.app.data;

import java.util.Locale;

/** Pure validation and budget planning for category edits. */
public final class CategoryChangePlanner {
    public static final String UNCATEGORIZED = "Chưa phân loại";

    private CategoryChangePlanner() {}

    public static String validateSaveName(String originalName, String requestedName,
                                          Iterable<String> existingNames) {
        String name = requestedName == null ? "" : requestedName.trim();
        if (name.isEmpty() || MoneyTransaction.SPLIT_CATEGORY.equalsIgnoreCase(name)) {
            throw new IllegalArgumentException("Invalid category name");
        }
        String original = originalName == null ? null : originalName.trim();
        if (original != null && UNCATEGORIZED.equalsIgnoreCase(original)
                && !original.equals(name)) {
            throw new IllegalArgumentException("Cannot rename the uncategorized category");
        }
        if (existingNames != null) {
            for (String existingName : existingNames) {
                if (existingName == null) continue;
                if (original != null && original.equalsIgnoreCase(existingName.trim())) continue;
                if (name.equalsIgnoreCase(existingName.trim())) {
                    throw new IllegalArgumentException("Category name already exists");
                }
            }
        }
        return name;
    }

    public static String validateMergeNames(String fromName, String intoName) {
        String from = fromName == null ? "" : fromName.trim();
        String into = intoName == null ? "" : intoName.trim();
        if (from.isEmpty() || into.isEmpty()) throw new IllegalArgumentException("Unknown category");
        if (UNCATEGORIZED.equalsIgnoreCase(from)) {
            throw new IllegalArgumentException("Cannot merge the uncategorized category");
        }
        return into;
    }

    public static String reassignmentForDelete(String name, String reassignTo) {
        String source = name == null ? "" : name.trim();
        if (source.isEmpty() || UNCATEGORIZED.equalsIgnoreCase(source)) {
            throw new IllegalArgumentException("Cannot delete the uncategorized category");
        }
        String target = reassignTo == null ? UNCATEGORIZED : reassignTo.trim();
        if (target.isEmpty() || source.equalsIgnoreCase(target)) {
            throw new IllegalArgumentException("Invalid reassignment category");
        }
        return target;
    }

    /** Keeps the destination budget and adds the source budget when both exist. */
    public static Long mergedBudgetLimit(Long sourceLimit, Long destinationLimit) {
        if (sourceLimit == null) return destinationLimit;
        if (destinationLimit == null) return sourceLimit;
        return sourceLimit + destinationLimit;
    }

    /** Sheet/database category types are conservative: unknown or blank values become ALL. */
    public static String normalizeType(String type) {
        String normalized = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        return TransactionType.INCOME.name().equals(normalized)
                || TransactionType.EXPENSE.name().equals(normalized)
            ? normalized : Category.TYPE_ALL;
    }
}
