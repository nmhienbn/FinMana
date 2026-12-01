package com.finmana.app.data;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pure FIFO/manual allocation of debt repayments, with unmatched money left as excess. */
public final class RepaymentAllocator {
    /** Immutable remaining-debt input; source is optional for manually constructed inputs. */
    public static final class OpenDebt {
        public final String syncId;
        public final String counterparty;
        public final long occurredAt;
        public final long remainingAmount;
        public final MoneyTransaction source;

        public OpenDebt(String syncId, String counterparty, long occurredAt, long remainingAmount) {
            this(syncId, counterparty, occurredAt, remainingAmount, null);
        }

        private OpenDebt(String syncId, String counterparty, long occurredAt,
                         long remainingAmount, MoneyTransaction source) {
            this.syncId = syncId == null ? "" : syncId;
            this.counterparty = counterparty == null ? "" : counterparty;
            this.occurredAt = occurredAt;
            this.remainingAmount = remainingAmount;
            this.source = source;
        }
    }

    public static final class Allocation {
        public final String targetSyncId;
        public final long allocatedAmount;
        /** Short alias convenient for editor models. */
        public final long amount;

        public Allocation(String targetSyncId, long allocatedAmount) {
            this.targetSyncId = targetSyncId == null ? "" : targetSyncId;
            this.allocatedAmount = allocatedAmount;
            this.amount = allocatedAmount;
        }
    }

    public static final class Result {
        public final List<Allocation> allocations;
        public final long allocatedAmount;
        public final long excessAmount;
        /** Money not linked to debt and therefore handled as an ordinary transaction. */
        public final long excess;

        private Result(List<Allocation> allocations, long allocatedAmount, long excess) {
            this.allocations = Collections.unmodifiableList(allocations);
            this.allocatedAmount = allocatedAmount;
            this.excessAmount = excess;
            this.excess = excess;
        }
    }

    /** A matching person's open debts, ordered oldest-first for immediate allocation. */
    public static final class MatchSuggestion {
        public final String counterparty;
        public final List<OpenDebt> openDebts;
        public final long totalRemaining;

        private MatchSuggestion(String counterparty, List<OpenDebt> openDebts,
                                long totalRemaining) {
            this.counterparty = counterparty;
            this.openDebts = Collections.unmodifiableList(openDebts);
            this.totalRemaining = totalRemaining;
        }
    }

    private RepaymentAllocator() {}

    /** Allocates incoming receivable repayments or outgoing payable repayments, oldest first. */
    public static Result allocate(TransactionType repaymentType, long repaymentAmount,
                                  List<OpenDebt> openDebts) {
        validateDirection(repaymentType);
        if (repaymentAmount <= 0) {
            throw new IllegalArgumentException("Repayment amount must be positive");
        }
        List<OpenDebt> ordered = usableDebts(openDebts, null);
        OpenDebt exact = uniqueExactMatch(repaymentAmount, ordered);
        if (exact != null) {
            return new Result(new ArrayList<>(Collections.singletonList(
                new Allocation(exact.syncId, repaymentAmount))), repaymentAmount, 0);
        }
        ordered.sort(Comparator.comparingLong(debt -> debt.occurredAt));
        return allocateOldestFirst(repaymentAmount, ordered);
    }

    /** FIFO allocation restricted to explicitly selected target ids. */
    public static Result allocateSelected(TransactionType repaymentType, long repaymentAmount,
                                          List<OpenDebt> openDebts,
                                          Collection<String> selectedTargetIds) {
        validateDirection(repaymentType);
        if (repaymentAmount <= 0) {
            throw new IllegalArgumentException("Repayment amount must be positive");
        }
        if (selectedTargetIds == null || selectedTargetIds.isEmpty()) {
            throw new IllegalArgumentException("At least one target debt must be selected");
        }
        Set<String> selected = new HashSet<>(selectedTargetIds);
        List<OpenDebt> ordered = usableDebts(openDebts, selected);
        if (ordered.size() != selected.size()) {
            throw new IllegalArgumentException("Selected debt targets must be open and unique");
        }
        ordered.sort(Comparator.comparingLong(debt -> debt.occurredAt));
        return allocateOldestFirst(repaymentAmount, ordered);
    }

    /**
     * Manual allocation for user-entered amounts. The sum may be below the payment; the
     * difference is excess. No requested amount may exceed its target's remaining balance.
     */
    public static Result allocateManual(TransactionType repaymentType, long repaymentAmount,
                                        List<OpenDebt> openDebts,
                                        List<Allocation> requestedAllocations) {
        validateDirection(repaymentType);
        if (repaymentAmount <= 0) {
            throw new IllegalArgumentException("Repayment amount must be positive");
        }
        List<OpenDebt> available = usableDebts(openDebts, null);
        long allocated = 0;
        Set<String> used = new HashSet<>();
        List<Allocation> result = new ArrayList<>();
        if (requestedAllocations != null) {
            for (Allocation requested : requestedAllocations) {
                if (requested == null || requested.targetSyncId.isEmpty()
                        || requested.allocatedAmount <= 0) {
                    throw new IllegalArgumentException("Manual allocations must be positive");
                }
                if (!used.add(requested.targetSyncId)) {
                    throw new IllegalArgumentException("A debt can only be allocated once");
                }
                OpenDebt target = find(available, requested.targetSyncId);
                if (target == null || requested.allocatedAmount > target.remainingAmount) {
                    throw new IllegalArgumentException("Allocation exceeds remaining debt");
                }
                allocated = Math.addExact(allocated, requested.allocatedAmount);
                if (allocated > repaymentAmount) {
                    throw new IllegalArgumentException("Allocations exceed repayment amount");
                }
                result.add(new Allocation(requested.targetSyncId, requested.allocatedAmount));
            }
        }
        return new Result(result, allocated, repaymentAmount - allocated);
    }

    /** Derives an open receivable/payable row, or returns null when closed or direction-mismatched. */
    public static OpenDebt openDebt(MoneyTransaction source, List<MoneyTransaction> allTransactions,
                                    TransactionType repaymentType) {
        validateDirection(repaymentType);
        long principal = principalFor(source, repaymentType);
        if (principal <= 0) return null;
        long repaid = FinanceCalculator.repaidAmount(source,
            allTransactions == null ? Collections.emptyList() : allTransactions);
        long remaining = repaid >= principal ? 0 : principal - repaid;
        if (remaining <= 0) return null;
        return new OpenDebt(source.syncId, source.debtParty, source.occurredAt, remaining, source);
    }

    /** Extracts all currently open debts for one repayment direction without mutating the input. */
    public static List<OpenDebt> openDebts(TransactionType repaymentType,
                                           List<MoneyTransaction> allTransactions) {
        validateDirection(repaymentType);
        if (allTransactions == null || allTransactions.isEmpty()) return Collections.emptyList();
        List<OpenDebt> result = new ArrayList<>();
        for (MoneyTransaction source : allTransactions) {
            OpenDebt open = openDebt(source, allTransactions, repaymentType);
            if (open != null) result.add(open);
        }
        return result;
    }

    /**
     * Suggests the most recently active matching person and all of that person's open debts.
     * Counterparty comparison is accent/case insensitive and understands joined legacy names.
     */
    public static MatchSuggestion suggestMatch(String counterparty, TransactionType repaymentType,
                                               List<MoneyTransaction> allTransactions) {
        List<OpenDebt> candidates = openDebts(repaymentType, allTransactions);
        String selectedName = "";
        long latest = Long.MIN_VALUE;
        for (OpenDebt candidate : candidates) {
            if (!DebtNames.matchesCounterparty(candidate.counterparty, counterparty)) continue;
            for (String name : DebtNames.splitPartyNames(candidate.counterparty)) {
                if (DebtNames.matchesCounterparty(name, counterparty)
                        && candidate.occurredAt >= latest) {
                    latest = candidate.occurredAt;
                    selectedName = name;
                }
            }
        }
        if (selectedName.isEmpty()) return null;

        List<OpenDebt> matching = new ArrayList<>();
        long total = 0;
        for (OpenDebt candidate : candidates) {
            if (!DebtNames.matchesCounterparty(candidate.counterparty, selectedName)) continue;
            matching.add(candidate);
            try {
                total = Math.addExact(total, candidate.remainingAmount);
            } catch (ArithmeticException overflow) {
                total = Long.MAX_VALUE;
            }
        }
        matching.sort(Comparator.comparingLong(debt -> debt.occurredAt));
        return new MatchSuggestion(selectedName, matching, total);
    }

    private static OpenDebt uniqueExactMatch(long repaymentAmount, List<OpenDebt> debts) {
        OpenDebt match = null;
        for (OpenDebt debt : debts) {
            if (debt.remainingAmount != repaymentAmount) continue;
            if (match != null) return null;
            match = debt;
        }
        return match;
    }

    private static Result allocateOldestFirst(long repaymentAmount, List<OpenDebt> ordered) {
        long remainingPayment = repaymentAmount;
        List<Allocation> allocations = new ArrayList<>();
        for (OpenDebt debt : ordered) {
            if (remainingPayment == 0) break;
            long amount = Math.min(remainingPayment, debt.remainingAmount);
            if (amount <= 0) continue;
            allocations.add(new Allocation(debt.syncId, amount));
            remainingPayment -= amount;
        }
        return new Result(allocations, repaymentAmount - remainingPayment, remainingPayment);
    }

    private static List<OpenDebt> usableDebts(List<OpenDebt> openDebts, Set<String> selected) {
        if (openDebts == null || openDebts.isEmpty()) return new ArrayList<>();
        List<OpenDebt> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (OpenDebt debt : openDebts) {
            if (debt == null || debt.syncId.isEmpty() || debt.remainingAmount <= 0
                    || (selected != null && !selected.contains(debt.syncId))) {
                continue;
            }
            if (!ids.add(debt.syncId)) {
                throw new IllegalArgumentException("Debt syncIds must be unique");
            }
            result.add(debt);
        }
        return result;
    }

    private static OpenDebt find(List<OpenDebt> debts, String syncId) {
        for (OpenDebt debt : debts) {
            if (debt.syncId.equals(syncId)) return debt;
        }
        return null;
    }

    private static long principalFor(MoneyTransaction source, TransactionType repaymentType) {
        if (source == null || source.deleted || source.syncId == null || source.syncId.isEmpty()) {
            return 0;
        }
        if (repaymentType == TransactionType.INCOME) {
            boolean receivable = MoneyTransaction.DEBT_KIND_NONE.equals(source.debtKind)
                    || MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN.equals(source.debtKind);
            return source.type == TransactionType.EXPENSE && receivable
                    ? Math.max(0, source.advancedAmount) : 0;
        }
        boolean payable = MoneyTransaction.DEBT_KIND_PAYABLE_LOAN.equals(source.debtKind)
                || MoneyTransaction.DEBT_KIND_PAYABLE_PAID_FOR_ME.equals(source.debtKind);
        return payable ? Math.max(0, source.amount) : 0;
    }

    private static void validateDirection(TransactionType repaymentType) {
        if (repaymentType != TransactionType.INCOME && repaymentType != TransactionType.EXPENSE) {
            throw new IllegalArgumentException("Repayment must be INCOME or EXPENSE");
        }
    }
}
