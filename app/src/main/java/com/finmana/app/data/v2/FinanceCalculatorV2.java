package com.finmana.app.data.v2;

import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Accounting over the v2 projection, with the legacy ledger supplying movement dates/types. */
public final class FinanceCalculatorV2 {
    private final List<MoneyTransaction> ledger = new ArrayList<>();
    private final List<MoneyTransaction> allLegacy = new ArrayList<>();
    private final Map<String, MoneyTransaction> legacyById = new HashMap<>();
    private final ModelV2Snapshot snapshot;
    private final Map<String, List<TransactionSplitEntity>> splitsByTransaction = new HashMap<>();
    private final Map<String, Long> paymentsByTransaction = new HashMap<>();
    private final Map<String, Long> paymentsByDebt = new HashMap<>();
    private final Map<String, Long> receivablePrincipalByComponent = new HashMap<>();
    private final Map<String, DebtEntity> debtsById = new HashMap<>();

    public FinanceCalculatorV2(List<MoneyTransaction> legacyLedger, ModelV2Snapshot snapshot) {
        this.snapshot = snapshot == null ? new ModelV2Snapshot() : snapshot;
        Set<String> ledgerIds = new HashSet<>(this.snapshot.ledgerTransactionSyncIds);
        if (legacyLedger != null) {
            List<MoneyTransaction> ordered = new ArrayList<>();
            for (MoneyTransaction transaction : legacyLedger) {
                if (transaction == null || transaction.deleted) continue;
                allLegacy.add(transaction);
                legacyById.put(text(transaction.syncId), transaction);
                if (ledgerIds.contains(text(transaction.syncId))) {
                    ordered.add(transaction);
                }
            }
            ordered.sort(Comparator.comparing((MoneyTransaction item) -> text(item.syncId))
                .thenComparingLong(item -> item.occurredAt));
            ledger.addAll(ordered);
        }
        indexSnapshot();
    }

    public long income(long fromInclusive, long toExclusive) {
        long total = 0;
        for (MoneyTransaction transaction : ledger) {
            if (transaction.type != TransactionType.INCOME || !inRange(transaction.occurredAt,
                    fromInclusive, toExclusive) || transaction.internalTransfer) {
                continue;
            }
            String transactionId = text(transaction.syncId);
            List<TransactionSplitEntity> parts = splitsByTransaction.get(transactionId);
            if (parts == null || parts.isEmpty()) {
                total += transaction.isRefund()
                    ? FinanceCalculator.incomeForReport(transaction, allLegacy)
                    : nonNegative(transaction.amount - linkedPayment(transactionId));
                continue;
            }
            long allocated = 0;
            for (TransactionSplitEntity part : parts) {
                allocated += part.amount;
                total += nonNegative(part.amount - linkedPayment(splitPaymentId(part.syncId)));
            }
            long remainder = nonNegative(transaction.amount - allocated);
            total += nonNegative(remainder - linkedPayment(transactionId));
        }
        return total;
    }

    public long expense(long fromInclusive, long toExclusive) {
        return expense(fromInclusive, toExclusive, null);
    }

    public Map<String, Long> expenseByCategory(long fromInclusive, long toExclusive) {
        Map<String, Long> totals = new HashMap<>();
        expense(fromInclusive, toExclusive, totals);
        List<String> categories = new ArrayList<>(totals.keySet());
        Collections.sort(categories);
        Map<String, Long> ordered = new LinkedHashMap<>();
        for (String category : categories) ordered.put(category, totals.get(category));
        return ordered;
    }

    /** Sum of independently clamped THEY_OWE balances. */
    public long totalReceivableRemaining() {
        return totalRemaining(DebtEntity.DIRECTION_THEY_OWE);
    }

    /** Sum of independently clamped I_OWE balances. */
    public long totalPayableRemaining() {
        return totalRemaining(DebtEntity.DIRECTION_I_OWE);
    }

    public long remaining(String debtSyncId) {
        DebtEntity debt = debtsById.get(text(debtSyncId));
        if (debt == null || debt.deleted) return 0;
        return nonNegative(debt.principal - value(paymentsByDebt, debt.syncId));
    }

    private long expense(long fromInclusive, long toExclusive, Map<String, Long> byCategory) {
        long total = 0;
        for (MoneyTransaction transaction : ledger) {
            if (transaction.type != TransactionType.EXPENSE || !inRange(transaction.occurredAt,
                    fromInclusive, toExclusive) || transaction.internalTransfer) {
                continue;
            }
            String transactionId = text(transaction.syncId);
            List<TransactionSplitEntity> parts = splitsByTransaction.get(transactionId);
            if (parts == null || parts.isEmpty()) {
                long amount = personalExpense(transactionId, null, transaction.amount);
                total += amount;
                addCategory(byCategory, text(transaction.category), amount);
                continue;
            }

            long allocated = 0;
            for (TransactionSplitEntity part : parts) {
                allocated += part.amount;
                long amount = personalExpense(transactionId, part.syncId, part.amount);
                total += amount;
                addCategory(byCategory, text(part.categoryName), amount);
            }
            long remainder = nonNegative(transaction.amount - allocated);
            long amount = personalExpense(transactionId, null, remainder);
            total += amount;
            addCategory(byCategory, text(transaction.category), amount);
        }

        // This non-bank personal expense exists only as a debt in v2. Repayments settle the
        // payable later; they never reduce the expense recorded on the payable's own date.
        for (DebtEntity debt : snapshot.debts) {
            if (!debt.deleted && DebtEntity.DIRECTION_I_OWE.equals(debt.direction)
                    && DebtEntity.KIND_PAID_FOR_ME.equals(debt.kind)
                    && inRange(debt.createdAt, fromInclusive, toExclusive)) {
                long amount = nonNegative(debt.principal);
                total += amount;
                addCategory(byCategory, text(debt.categoryName), amount);
            }
        }
        return total;
    }

    private long personalExpense(String transactionId, String splitId, long amount) {
        long advanced = value(receivablePrincipalByComponent, componentKey(transactionId, splitId));
        String paymentId = splitId == null ? transactionId : splitPaymentId(splitId);
        MoneyTransaction source = legacyById.get(paymentId);
        long refunded = source == null || amount != source.amount ? 0 : source.refundedAmount;
        return nonNegative(amount - advanced - linkedPayment(paymentId) - refunded);
    }

    /** Phase-1 payments retain the legacy child id, while split syncIds add the sp- prefix. */
    private static String splitPaymentId(String splitId) {
        return splitId != null && splitId.startsWith("sp-") ? splitId.substring(3) : text(splitId);
    }

    private long linkedPayment(String transactionId) {
        return value(paymentsByTransaction, text(transactionId));
    }

    private long totalRemaining(String direction) {
        long total = 0;
        for (DebtEntity debt : snapshot.debts) {
            if (!debt.deleted && direction.equals(debt.direction)) total += remaining(debt.syncId);
        }
        return total;
    }

    private void indexSnapshot() {
        for (TransactionSplitEntity split : snapshot.splits) {
            if (split == null) continue;
            splitsByTransaction.computeIfAbsent(text(split.transactionSyncId),
                ignored -> new ArrayList<>()).add(split);
        }
        Comparator<TransactionSplitEntity> order = Comparator
            .comparingInt((TransactionSplitEntity item) -> item.position)
            .thenComparing(item -> text(item.syncId));
        for (List<TransactionSplitEntity> parts : splitsByTransaction.values()) parts.sort(order);

        for (DebtEntity debt : snapshot.debts) {
            if (debt == null || debt.deleted) continue;
            debtsById.put(text(debt.syncId), debt);
            if (DebtEntity.DIRECTION_THEY_OWE.equals(debt.direction)
                    && (DebtEntity.KIND_BILL.equals(debt.kind)
                        || DebtEntity.KIND_ADVANCE.equals(debt.kind)
                        || DebtEntity.KIND_LOAN.equals(debt.kind))) {
                String key = componentKey(debt.originTransactionSyncId, debt.splitSyncId);
                receivablePrincipalByComponent.merge(key, debt.principal, Long::sum);
            }
        }
        for (DebtPaymentEntity payment : snapshot.payments) {
            if (payment == null) continue;
            paymentsByDebt.merge(text(payment.debtSyncId), payment.amount, Long::sum);
            if (payment.transactionSyncId != null) {
                paymentsByTransaction.merge(text(payment.transactionSyncId), payment.amount,
                    Long::sum);
            }
        }
    }

    private static String componentKey(String transactionId, String splitId) {
        return text(transactionId) + "\u0000" + (splitId == null ? "" : text(splitId));
    }

    private static void addCategory(Map<String, Long> totals, String category, long amount) {
        if (totals != null && amount > 0) totals.merge(text(category), amount, Long::sum);
    }

    private static long value(Map<String, Long> values, String key) {
        Long value = values.get(text(key));
        return value == null ? 0 : value;
    }

    private static boolean inRange(long value, long fromInclusive, long toExclusive) {
        return value >= fromInclusive && value < toExclusive;
    }

    private static long nonNegative(long value) {
        return Math.max(0, value);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
