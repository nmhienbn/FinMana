package com.finmana.app.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Pure JVM helpers for displaying, filtering and editing split transactions. */
public final class SplitSupport {
    public static final String UNCATEGORIZED = "Chưa phân loại";
    public static final int MAX_PARTS = 20;

    public enum ValidationError {
        TOO_FEW_PARTS,
        ZERO_AMOUNT,
        OVER_ALLOCATED,
        UNDER_ALLOCATED,
        TOO_MANY
    }

    private SplitSupport() {}

    /** Returns active parts grouped by parent id, stably sorted by splitPosition. */
    public static Map<String, List<MoneyTransaction>> partsByParent(
            List<MoneyTransaction> all) {
        Map<String, List<MoneyTransaction>> result = new LinkedHashMap<>();
        if (all == null) return result;
        for (MoneyTransaction tx : all) {
            if (tx == null || tx.deleted || !tx.isSplitPart()) continue;
            String parentId = tx.parentSyncId;
            if (parentId == null || parentId.trim().isEmpty()) continue;
            result.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(tx);
        }
        Comparator<MoneyTransaction> byPosition =
            Comparator.comparingInt(tx -> tx.splitPosition);
        for (List<MoneyTransaction> parts : result.values()) {
            parts.sort(byPosition);
        }
        return result;
    }

    /** Active rows for the main list: ordinary transactions and split parents, never parts. */
    public static List<MoneyTransaction> topLevel(List<MoneyTransaction> all) {
        List<MoneyTransaction> result = new ArrayList<>();
        if (all == null) return result;
        for (MoneyTransaction tx : all) {
            if (tx != null && !tx.deleted && !tx.isSplitPart()) result.add(tx);
        }
        return result;
    }

    /** A split parent's own note is replaced by the notes on its active parts. */
    public static boolean needsNote(MoneyTransaction tx, List<MoneyTransaction> parts) {
        if (tx == null) return false;
        if (!tx.isSplitParent()) return isBlank(tx.note);
        if (parts == null) return false;
        for (MoneyTransaction part : parts) {
            if (part != null && !part.deleted && isBlank(part.note)) return true;
        }
        return false;
    }

    /** Returns whether a top-level row still needs a category assigned. */
    public static boolean needsCategory(MoneyTransaction tx, List<MoneyTransaction> parts) {
        if (tx == null || tx.deleted || tx.internalTransfer) return false;
        // A loan (expense fully advanced for someone) or a repayment is not spending or
        // earning of the owner, so there is nothing to categorise.
        if (tx.isRepayment() || tx.isRefund()) return false;
        if (!tx.isSplitParent() && tx.advancedAmount > 0 && tx.advancedAmount >= tx.amount) {
            return false;
        }
        if (!tx.isSplitParent()) {
            return isBlank(tx.category) || UNCATEGORIZED.equalsIgnoreCase(tx.category.trim());
        }
        if (parts == null) return false;
        for (MoneyTransaction part : parts) {
            if (part == null || part.deleted) continue;
            if (isBlank(part.category)
                    || UNCATEGORIZED.equalsIgnoreCase(part.category.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Matches the parent fields and amount digits, or a part's category, note or
     * amount. {@code digits} is the caller's digit-only form of {@code query};
     * passing null derives it here.
     */
    public static boolean matchesQuery(MoneyTransaction tx, List<MoneyTransaction> parts,
                                       String query, String digits) {
        if (tx == null) return false;
        String normalized = normalize(query);
        if (normalized.isEmpty()) return true;
        String queryDigits = digits == null ? onlyDigits(normalized) : onlyDigits(digits);

        if (contains(tx.category, normalized)
            || contains(tx.note, normalized)
            || contains(tx.sourceName, normalized)
            || contains(tx.rawNotification, normalized)
            || amountMatches(tx.amount, queryDigits)) {
            return true;
        }
        if (!tx.isSplitParent() || parts == null) return false;
        for (MoneyTransaction part : parts) {
            if (part == null || part.deleted) continue;
            if (contains(part.category, normalized)
                || contains(part.note, normalized)
                || amountMatches(part.amount, queryDigits)) {
                return true;
            }
        }
        return false;
    }

    /** Matches either the parent's category or any active split part's category. */
    public static boolean matchesCategory(MoneyTransaction tx, List<MoneyTransaction> parts,
                                          String category) {
        if (tx == null || category == null) return false;
        if (UNCATEGORIZED.equalsIgnoreCase(category.trim())) {
            return isUncategorized(tx, parts);
        }
        if (sameCategory(tx.category, category)) return true;
        if (!tx.isSplitParent() || parts == null) return false;
        for (MoneyTransaction part : parts) {
            if (part != null && !part.deleted && sameCategory(part.category, category)) {
                return true;
            }
        }
        return false;
    }

    /** For a split, an uncategorized active part makes the parent match this filter. */
    public static boolean isUncategorized(MoneyTransaction tx, List<MoneyTransaction> parts) {
        if (tx == null) return false;
        if (tx.isSplitParent() && parts != null) {
            boolean hasActivePart = false;
            for (MoneyTransaction part : parts) {
                if (part == null || part.deleted) continue;
                hasActivePart = true;
                if (isBlank(part.category)
                    || UNCATEGORIZED.equalsIgnoreCase(part.category.trim())) {
                    return true;
                }
            }
            if (hasActivePart) return false;
        }
        return isBlank(tx.category) || UNCATEGORIZED.equalsIgnoreCase(tx.category.trim());
    }

    /**
     * Amount represented by a top-level row. For a split this is the active
     * allocated parts plus the parent's still-unallocated amount.
     */
    public static long displayNet(MoneyTransaction tx, List<MoneyTransaction> parts) {
        if (tx == null) return 0;
        if (!tx.isSplitParent()) return tx.amount;
        long result = Math.max(0, tx.unallocatedAmount());
        if (parts != null) {
            for (MoneyTransaction part : parts) {
                if (part != null && !part.deleted) result += part.amount;
            }
        }
        return result;
    }

    /** Total minus every supplied amount; null amount entries count as zero. */
    public static long remaining(long total, List<Long> amounts) {
        long result = total;
        if (amounts != null) {
            for (Long amount : amounts) {
                if (amount != null) result -= amount;
            }
        }
        return result;
    }

    /** Returns a copy whose final entry makes the amounts add up to total. */
    public static List<Long> autoFillLast(long total, List<Long> amounts) {
        if (amounts == null || amounts.isEmpty()) {
            throw new IllegalArgumentException("At least one split amount is required");
        }
        List<Long> result = new ArrayList<>(amounts);
        long beforeLast = 0;
        for (int i = 0; i < result.size() - 1; i++) {
            Long amount = result.get(i);
            if (amount != null) beforeLast += amount;
        }
        result.set(result.size() - 1, total - beforeLast);
        return result;
    }

    /** Splits into equal leading parts, with the final part taking the remainder. */
    public static List<Long> splitEvenly(long total, int count) {
        if (count <= 0) throw new IllegalArgumentException("Part count must be positive");
        if (total < 0) throw new IllegalArgumentException("Total must not be negative");
        List<Long> result = new ArrayList<>(count);
        long each = total / count;
        for (int i = 0; i < count; i++) result.add(each);
        result.set(count - 1, each + total % count);
        return result;
    }

    /** Returns null for a valid allocation; over-allocation wins over an auto negative remainder. */
    public static ValidationError validate(long total, List<Long> amounts) {
        int count = amounts == null ? 0 : amounts.size();
        if (count < 2) return ValidationError.TOO_FEW_PARTS;
        if (count > MAX_PARTS) return ValidationError.TOO_MANY;
        long remaining = remaining(total, amounts);
        if (remaining < 0) return ValidationError.OVER_ALLOCATED;
        for (Long amount : amounts) {
            if (amount != null && amount < 0) return ValidationError.OVER_ALLOCATED;
            if (amount == null || amount == 0) return ValidationError.ZERO_AMOUNT;
        }
        if (remaining > 0) return ValidationError.UNDER_ALLOCATED;
        return null;
    }

    /** Only category/amount changes may trigger another over-budget notification. */
    public static boolean budgetChanged(MoneyTransaction before, MoneyTransaction after) {
        if (after == null) return false;
        return before == null || budgetChanged(before.category, before.amount,
            after.category, after.amount);
    }

    public static boolean budgetChanged(String beforeCategory, long beforeAmount,
                                        String afterCategory, long afterAmount) {
        return beforeAmount != afterAmount || !Objects.equals(beforeCategory, afterCategory);
    }

    /** A split whose allocated total differs from its parent amount needs manual review. */
    public static boolean needsReview(MoneyTransaction parent, List<MoneyTransaction> parts) {
        if (parent == null || !parent.isSplitParent()) return false;
        if (parts == null) return parent.splitTotal != parent.amount;
        long allocated = 0;
        for (MoneyTransaction part : parts) {
            if (part != null && !part.deleted) allocated += part.amount;
        }
        return allocated != parent.amount;
    }

    /** Existing repayments prefer the first Chi hộ part, otherwise they stay on the parent. */
    public static String repaymentSplitTarget(List<MoneyTransaction> parts, String parentSyncId) {
        if (parts != null) {
            for (MoneyTransaction part : parts) {
                if (part != null && part.isAdvance()) return part.syncId;
            }
        }
        return parentSyncId;
    }

    /** Moves debt linkage from child rows back onto their unsplit parent. */
    public static void consolidateRepaymentDetails(MoneyTransaction parent,
                                                    List<MoneyTransaction> parts) {
        if (parent == null) return;
        parent.advancedAmount = 0;
        parent.debtParty = "";
        parent.reimbursementForSyncId = "";
        if (parts == null) return;
        if (parent.type == TransactionType.EXPENSE) {
            for (MoneyTransaction part : parts) {
                if (part == null || part.type != TransactionType.EXPENSE
                        || part.advancedAmount <= 0) continue;
                parent.advancedAmount += part.advancedAmount;
                if (parent.debtParty.isEmpty()) {
                    parent.debtParty = part.debtParty == null ? "" : part.debtParty;
                }
            }
        } else if (parent.type == TransactionType.INCOME && !parts.isEmpty()) {
            String common = null;
            boolean allSame = true;
            for (MoneyTransaction part : parts) {
                String target = part == null || part.reimbursementForSyncId == null
                    ? "" : part.reimbursementForSyncId;
                if (target.isEmpty() || (common != null && !common.equals(target))) {
                    allSame = false;
                    break;
                }
                common = target;
            }
            if (allSame && common != null) parent.reimbursementForSyncId = common;
        }
    }

    /** Collects all editor errors without converting drafts away from their form model. */
    public static java.util.Set<ValidationError> validateDrafts(long total,
                                                                 List<SplitDraft> drafts) {
        java.util.EnumSet<ValidationError> errors = java.util.EnumSet.noneOf(ValidationError.class);
        int count = drafts == null ? 0 : drafts.size();
        if (count < 2) errors.add(ValidationError.TOO_FEW_PARTS);
        if (count > MAX_PARTS) errors.add(ValidationError.TOO_MANY);
        long allocated = 0;
        if (drafts != null) {
            for (SplitDraft draft : drafts) {
                if (draft == null || draft.amount <= 0) errors.add(ValidationError.ZERO_AMOUNT);
                if (draft != null) allocated += draft.amount;
            }
        }
        if (allocated > total) errors.add(ValidationError.OVER_ALLOCATED);
        else if (allocated < total) errors.add(ValidationError.UNDER_ALLOCATED);
        return errors;
    }

    private static boolean amountMatches(long amount, String digits) {
        return !digits.isEmpty() && String.valueOf(Math.abs(amount)).contains(digits);
    }

    private static boolean sameCategory(String left, String right) {
        return left != null && left.trim().equalsIgnoreCase(right.trim());
    }

    private static boolean contains(String value, String normalizedQuery) {
        return value != null && normalize(value).contains(normalizedQuery);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String onlyDigits(String value) {
        return value == null ? "" : value.replaceAll("[^0-9]", "");
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
