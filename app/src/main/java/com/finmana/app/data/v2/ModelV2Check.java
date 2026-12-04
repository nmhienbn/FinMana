package com.finmana.app.data.v2;

import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionType;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Debug check: v2 totals must equal the legacy (v9) totals on the same rows. */
public final class ModelV2Check {
    private ModelV2Check() {
    }

    /** Returns an empty list when everything matches, otherwise one line per mismatch. */
    public static List<String> compare(List<MoneyTransaction> active, ModelV2Snapshot snapshot,
                                       ZoneId zone) {
        List<String> problems = new ArrayList<>();
        List<MoneyTransaction> ledger = new ArrayList<>();
        for (MoneyTransaction t : active) {
            if (snapshot.ledgerTransactionSyncIds.contains(t.syncId)) ledger.add(t);
        }
        FinanceCalculatorV2 v2 = new FinanceCalculatorV2(ledger, snapshot);
        YearMonth first = null;
        YearMonth last = null;
        for (MoneyTransaction t : active) {
            YearMonth m = YearMonth.from(java.time.Instant.ofEpochMilli(t.occurredAt).atZone(zone));
            if (first == null || m.isBefore(first)) first = m;
            if (last == null || m.isAfter(last)) last = m;
        }
        if (first != null) {
            for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) {
                long from = m.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli();
                long to = m.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli();
                comparePeriod(m.toString(), active, v2, from, to, problems);
            }
        }
        comparePeriod("all", active, v2, Long.MIN_VALUE, Long.MAX_VALUE, problems);
        long receivable = 0;
        long payable = 0;
        for (MoneyTransaction s : active) {
            if (s.isAdvance()) receivable += FinanceCalculator.remainingDebt(s, active);
            if (s.isPayable()) payable += FinanceCalculator.remainingPayable(s, active);
        }
        if (receivable != v2.totalReceivableRemaining()) {
            problems.add("receivable v9=" + receivable + " v2=" + v2.totalReceivableRemaining());
        }
        if (payable != v2.totalPayableRemaining()) {
            problems.add("payable v9=" + payable + " v2=" + v2.totalPayableRemaining());
        }
        return problems;
    }

    private static void comparePeriod(String label, List<MoneyTransaction> active,
                                      FinanceCalculatorV2 v2, long from, long to,
                                      List<String> problems) {
        List<MoneyTransaction> period = new ArrayList<>();
        long income = 0;
        long expense = 0;
        for (MoneyTransaction t : active) {
            if (t.occurredAt < from || t.occurredAt >= to) continue;
            period.add(t);
            if (t.type == TransactionType.INCOME) {
                income += FinanceCalculator.incomeForReport(t, active);
            } else expense += FinanceCalculator.expenseForReport(t);
        }
        long v2Income = v2.income(from, to);
        long v2Expense = v2.expense(from, to);
        if (income != v2Income) problems.add(label + " income v9=" + income + " v2=" + v2Income);
        if (expense != v2Expense) problems.add(label + " expense v9=" + expense + " v2=" + v2Expense);
        Map<String, Long> legacy = FinanceCalculator.expenseByCategory(period, false);
        Map<String, Long> current = v2.expenseByCategory(from, to);
        if (!Objects.equals(legacy, current)) {
            problems.add(label + " categories v9=" + legacy + " v2=" + current);
        }
    }
}
