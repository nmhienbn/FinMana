package com.finmana.app.data;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pure refund linkage, reporting and candidate-selection rules. */
public final class RefundSupport {
    public static final int CANDIDATE_WINDOW_DAYS = 90;
    public static final int SUGGESTION_WINDOW_DAYS = 60;
    private static final long DAY_MILLIS = 86_400_000L;

    private RefundSupport() {}

    public static boolean isRefund(MoneyTransaction transaction) {
        return transaction != null
            && transaction.type == TransactionType.INCOME
            && MoneyTransaction.DEBT_KIND_REFUND.equals(transaction.debtKind);
    }

    /** Recomputes every stored derived value and returns the rows whose value changed. */
    public static List<MoneyTransaction> recompute(List<MoneyTransaction> transactions) {
        List<MoneyTransaction> rows = transactions == null
            ? Collections.emptyList() : transactions;
        Map<String, Long> refundsByTarget = new HashMap<>();
        for (MoneyTransaction transaction : rows) {
            if (!isActiveRefund(transaction) || transaction.reimbursementForSyncId.isEmpty()) {
                continue;
            }
            String targetId = transaction.reimbursementForSyncId;
            long previous = value(refundsByTarget, targetId);
            refundsByTarget.put(targetId, saturatedAdd(previous,
                Math.max(0, transaction.amount)));
        }

        List<MoneyTransaction> changed = new ArrayList<>();
        for (MoneyTransaction transaction : rows) {
            if (transaction == null) continue;
            long refunded = transaction.type == TransactionType.EXPENSE
                ? Math.min(transaction.refundableAmount(), value(refundsByTarget, transaction.syncId))
                : 0;
            if (transaction.refundedAmount != refunded) {
                transaction.refundedAmount = refunded;
                changed.add(transaction);
            }
        }
        return changed;
    }

    /** Active refunds linked to one purchase, oldest first for deterministic excess allocation. */
    public static List<MoneyTransaction> linkedRefunds(String purchaseSyncId,
                                                        List<MoneyTransaction> transactions) {
        if (purchaseSyncId == null || purchaseSyncId.isEmpty() || transactions == null) {
            return new ArrayList<>();
        }
        List<MoneyTransaction> result = new ArrayList<>();
        for (MoneyTransaction transaction : transactions) {
            if (isActiveRefund(transaction)
                    && purchaseSyncId.equals(transaction.reimbursementForSyncId)) {
                result.add(transaction);
            }
        }
        result.sort(refundOrder());
        return result;
    }

    /** The part of a refund exceeding the purchase's remaining refundable amount is income. */
    public static long excessIncome(MoneyTransaction refund,
                                    Iterable<MoneyTransaction> transactions) {
        if (!isRefund(refund) || text(refund.reimbursementForSyncId).isEmpty()) return 0;
        if (transactions == null) return 0;
        MoneyTransaction purchase = null;
        List<MoneyTransaction> rows = new ArrayList<>();
        for (MoneyTransaction transaction : transactions) {
            if (transaction == null) continue;
            rows.add(transaction);
            if (refund.reimbursementForSyncId.equals(transaction.syncId)) purchase = transaction;
        }
        if (purchase == null || purchase.deleted) return 0;
        long alreadyRefunded = 0;
        for (MoneyTransaction other : linkedRefunds(purchase.syncId, rows)) {
            if (other == refund || sameIdentity(other, refund)) break;
            alreadyRefunded = saturatedAdd(alreadyRefunded, Math.max(0, other.amount));
        }
        long applicable = Math.min(Math.max(0, refund.amount),
            Math.max(0, purchase.refundableAmount() - alreadyRefunded));
        return Math.max(0, refund.amount - applicable);
    }

    /** Purchases from the preceding 90 days, exact/similar amounts first, then closest dates. */
    public static List<MoneyTransaction> candidates(long refundAmount, long refundOccurredAt,
                                                     List<MoneyTransaction> transactions) {
        return candidates(refundAmount, refundOccurredAt, transactions, CANDIDATE_WINDOW_DAYS);
    }

    static List<MoneyTransaction> candidates(long refundAmount, long refundOccurredAt,
                                             List<MoneyTransaction> transactions, int days) {
        List<MoneyTransaction> result = new ArrayList<>();
        if (transactions == null) return result;
        long earliest = refundOccurredAt - Math.max(0, days) * DAY_MILLIS;
        for (MoneyTransaction transaction : transactions) {
            if (!isEligiblePurchase(transaction) || transaction.occurredAt > refundOccurredAt
                    || transaction.occurredAt < earliest) {
                continue;
            }
            result.add(transaction);
        }
        Comparator<MoneyTransaction> order = Comparator
            .comparingInt((MoneyTransaction tx) -> amountGroup(tx.amount, refundAmount))
            .thenComparingLong(tx -> amountDistance(tx.amount, refundAmount))
            .thenComparingLong(tx -> refundOccurredAt - tx.occurredAt)
            .thenComparing(tx -> text(tx.syncId));
        result.sort(order);
        return result;
    }

    public static boolean isEligiblePurchase(MoneyTransaction transaction) {
        return transaction != null && !transaction.deleted
            && transaction.type == TransactionType.EXPENSE
            && !transaction.internalTransfer && !transaction.isRepayment()
            && !transaction.isSplitParent();
    }

    /** Finds the closest exact-amount purchase after detecting refund wording. */
    public static MoneyTransaction suggestPurchase(String text, long refundAmount,
                                                    long refundOccurredAt,
                                                    List<MoneyTransaction> transactions) {
        if (!hasRefundKeyword(text)) return null;
        for (MoneyTransaction candidate : candidates(refundAmount, refundOccurredAt,
                transactions, SUGGESTION_WINDOW_DAYS)) {
            if (candidate.amount == refundAmount) return candidate;
        }
        return null;
    }

    public static boolean hasRefundKeyword(String value) {
        String normalized = stripAccents(value).replaceAll("\\s+", " ");
        return normalized.matches(".*\\bhoan\\s+tien\\b.*")
            || normalized.matches(".*\\brefund\\b.*")
            || normalized.matches(".*\\bhoan\\s+tra\\b.*");
    }

    private static Comparator<MoneyTransaction> refundOrder() {
        return Comparator.comparingLong((MoneyTransaction tx) -> tx.occurredAt)
            .thenComparingLong(tx -> tx.id)
            .thenComparing(tx -> text(tx.syncId));
    }

    private static boolean isActiveRefund(MoneyTransaction transaction) {
        return isRefund(transaction) && !transaction.deleted
            && transaction.reimbursementForSyncId != null;
    }

    private static boolean sameIdentity(MoneyTransaction left, MoneyTransaction right) {
        if (left.id != 0 && right.id != 0) return left.id == right.id;
        return text(left.syncId).equals(text(right.syncId));
    }

    private static int amountGroup(long amount, long refundAmount) {
        if (amount == refundAmount) return 0;
        return amount > refundAmount ? 1 : 2;
    }

    private static long amountDistance(long left, long right) {
        return left >= right ? left - right : right - left;
    }

    private static long value(Map<String, Long> values, String key) {
        Long value = values.get(text(key));
        return value == null ? 0 : value;
    }

    private static long saturatedAdd(long left, long right) {
        if (right > 0 && left > Long.MAX_VALUE - right) return Long.MAX_VALUE;
        return left + right;
    }

    private static String stripAccents(String value) {
        if (value == null) return "";
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
            .toLowerCase(Locale.ROOT);
        return normalized.replace('đ', 'd');
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
