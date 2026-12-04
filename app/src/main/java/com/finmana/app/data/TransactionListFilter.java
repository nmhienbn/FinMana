package com.finmana.app.data;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Shared list filtering and report totals for transaction lists and filtered previews. */
public final class TransactionListFilter {
    private TransactionListFilter() {}

    public enum QuickFilter {
        ALL,
        UNCATEGORIZED,
        NEEDS_REVIEW,
        CATEGORY
    }

    public static final class Result {
        public final List<MoneyTransaction> items;
        public final Map<String, List<MoneyTransaction>> parts;
        public final int totalCount;
        public final long income;
        public final long expense;
        public final boolean showDateHeaders;

        Result(List<MoneyTransaction> items, Map<String, List<MoneyTransaction>> parts,
               int totalCount, long income, long expense, boolean showDateHeaders) {
            this.items = items;
            this.parts = parts;
            this.totalCount = totalCount;
            this.income = income;
            this.expense = expense;
            this.showDateHeaders = showDateHeaders;
        }
    }

    public static Result apply(List<MoneyTransaction> transactions,
                               long startInclusive, long endExclusive,
                               TransactionFilter.Criteria criteria, QuickFilter quickFilter,
                               @Nullable String quickCategory, @Nullable String searchQuery) {
        List<MoneyTransaction> inRange = new ArrayList<>();
        for (MoneyTransaction transaction : transactions) {
            if (transaction != null && PeriodRange.contains(transaction.occurredAt,
                    startInclusive, endExclusive)) {
                inRange.add(transaction);
            }
        }
        Map<String, List<MoneyTransaction>> parts = SplitSupport.partsByParent(inRange);
        List<MoneyTransaction> topLevel = criteria.apply(inRange);
        List<MoneyTransaction> result = new ArrayList<>();
        long income = 0;
        long expense = 0;
        String query = searchQuery == null ? "" : searchQuery;
        for (MoneyTransaction transaction : topLevel) {
            List<MoneyTransaction> children = parts.get(transaction.syncId);
            if (quickFilter == QuickFilter.UNCATEGORIZED
                    && !SplitSupport.needsCategory(transaction, children)) continue;
            if (quickFilter == QuickFilter.NEEDS_REVIEW
                    && !SplitSupport.needsReview(transaction, children)) continue;
            if (quickFilter == QuickFilter.CATEGORY
                    && !SplitSupport.matchesCategory(transaction, children, quickCategory)) continue;
            if (!TransactionSearch.matches(transaction, children, query)) continue;
            result.add(transaction);
            if (transaction.type == TransactionType.INCOME) {
                income += FinanceCalculator.incomeForReport(transaction);
            } else {
                expense += FinanceCalculator.expenseForReport(transaction);
            }
            if (children != null) {
                for (MoneyTransaction child : children) {
                    // Count only the parts the active category/person filter selects.
                    if (!criteria.countsPart(child)) continue;
                    if (quickFilter == QuickFilter.CATEGORY && !SplitSupport.matchesCategory(
                            child, null, quickCategory)) continue;
                    if (child.type == TransactionType.INCOME) {
                        income += FinanceCalculator.incomeForReport(child);
                    } else {
                        expense += FinanceCalculator.expenseForReport(child);
                    }
                }
            }
        }
        return new Result(result, parts, SplitSupport.topLevel(transactions).size(), income, expense,
            criteria.sortOrder == TransactionFilter.SortOrder.NEWEST
                || criteria.sortOrder == TransactionFilter.SortOrder.OLDEST);
    }
}
