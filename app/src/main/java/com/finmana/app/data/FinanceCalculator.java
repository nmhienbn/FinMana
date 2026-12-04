package com.finmana.app.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shared accounting rules so every screen reports split bills consistently. */
public final class FinanceCalculator {
    private FinanceCalculator() {}

    public static long incomeForReport(MoneyTransaction transaction) {
        return incomeForReport(transaction, null);
    }

    /** Refund excess needs the linked purchase and its other refunds for deterministic allocation. */
    public static long incomeForReport(MoneyTransaction transaction,
                                       Iterable<MoneyTransaction> allTransactions) {
        if (transaction == null || transaction.internalTransfer
                || MoneyTransaction.DEBT_KIND_PAYABLE_LOAN.equals(transaction.debtKind)) {
            return 0;
        }
        if (transaction.isRefund()) {
            return RefundSupport.excessIncome(transaction, allTransactions);
        }
        return transaction.isReimbursement() ? 0
            : Math.max(0, transaction.amount - transaction.splitTotal);
    }

    public static long expenseForReport(MoneyTransaction transaction) {
        return transaction.personalExpenseAmount();
    }

    /** Category totals using the same personal-expense rules as the dashboard and budgets. */
    public static Map<String, Long> expenseByCategory(Iterable<MoneyTransaction> transactions,
                                                        boolean hideProxy) {
        Map<String, Long> totals = new LinkedHashMap<>();
        for (MoneyTransaction tx : transactions) {
            if (tx.deleted || tx.type != TransactionType.EXPENSE) continue;
            if (hideProxy && (tx.isAdvance() || "Thu hộ".equals(tx.category)
                    || "Chi hộ".equals(tx.category))) continue;
            long amount = tx.personalExpenseAmount();
            if (amount > 0) totals.merge(tx.category, amount, Long::sum);
        }
        return totals;
    }

    /** Category totals using the same reportable-income rules as the dashboard. */
    public static Map<String, Long> incomeByCategory(Iterable<MoneyTransaction> transactions,
                                                       boolean hideProxy) {
        return incomeByCategory(transactions, transactions, hideProxy);
    }

    /** Period rows select what is displayed; all rows supply purchase/refund context. */
    public static Map<String, Long> incomeByCategory(Iterable<MoneyTransaction> transactions,
                                                       Iterable<MoneyTransaction> allTransactions,
                                                       boolean hideProxy) {
        Map<String, Long> totals = new LinkedHashMap<>();
        List<MoneyTransaction> rows = new ArrayList<>();
        for (MoneyTransaction tx : transactions) rows.add(tx);
        for (MoneyTransaction tx : rows) {
            if (tx.deleted || tx.type != TransactionType.INCOME) continue;
            if (hideProxy && ("Thu hộ".equals(tx.category) || "Chi hộ".equals(tx.category))) {
                continue;
            }
            long amount = incomeForReport(tx, allTransactions);
            if (amount > 0) totals.merge(tx.category, amount, Long::sum);
        }
        return totals;
    }

    public static long repaidAmount(String sourceSyncId, List<MoneyTransaction> transactions) {
        long total = 0;
        for (MoneyTransaction transaction : transactions) {
            if (!transaction.deleted && transaction.isRepayment()
                    && sourceSyncId.equals(transaction.reimbursementForSyncId)) {
                total += transaction.amount;
            }
        }
        return total;
    }

    public static long repaidAmount(MoneyTransaction source, List<MoneyTransaction> transactions) {
        long total = 0;
        TransactionType repaymentType = source.isPayable()
            ? TransactionType.EXPENSE : TransactionType.INCOME;
        for (MoneyTransaction transaction : transactions) {
            if (!transaction.deleted && transaction.isRepayment()
                    && transaction.type == repaymentType
                    && source.syncId.equals(transaction.reimbursementForSyncId)) {
                total += transaction.amount;
            }
        }
        return total;
    }

    public static long remainingDebt(MoneyTransaction source, List<MoneyTransaction> transactions) {
        return Math.max(0, source.debtPrincipalAmount() - repaidAmount(source, transactions));
    }

    public static long remainingPayable(MoneyTransaction source, List<MoneyTransaction> transactions) {
        return source.isPayable() ? remainingDebt(source, transactions) : 0;
    }
}
