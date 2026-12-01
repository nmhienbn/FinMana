package com.finmana.app.data.importer;

import com.finmana.app.data.MoneyTransaction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure-Java plan for marking statement matches and their cross-bank partners. */
public final class InternalTransferPlanner {
    private static final long PARTNER_WINDOW_MILLIS = 10 * 60 * 1000L;

    private InternalTransferPlanner() {
    }

    public static Plan plan(List<StatementEntry> entries,
                            Map<StatementEntry, MoneyTransaction> matchedTransactions,
                            List<MoneyTransaction> existing, Set<String> ownerNames,
                            String bankKey) {
        Plan plan = new Plan();
        if (entries == null || entries.isEmpty()) return plan;

        List<StatementEntry> internalEntries = new ArrayList<>();
        for (StatementEntry entry : entries) {
            if (InternalTransferDetector.isInternal(entry, ownerNames)) {
                plan.internalEntries.add(entry);
                internalEntries.add(entry);
            }
        }

        Set<MoneyTransaction> usedTransactions = identitySet();
        if (matchedTransactions != null) {
            for (StatementEntry entry : internalEntries) {
                MoneyTransaction matched = matchedTransactions.get(entry);
                if (canMark(matched) && !usedTransactions.contains(matched)) {
                    addUpdate(plan, usedTransactions, matched, entry, bankKey);
                }
            }
        }

        if (existing == null || existing.isEmpty()) return plan;
        for (StatementEntry entry : internalEntries) {
            MoneyTransaction closest = null;
            long closestDifference = Long.MAX_VALUE;
            for (MoneyTransaction candidate : existing) {
                if (!canMark(candidate) || usedTransactions.contains(candidate)
                        || candidate.type == entry.type || candidate.amount != entry.amount
                        || !StatementBanks.isDifferentBankSource(
                            candidate.sourcePackage, bankKey)) {
                    continue;
                }
                long difference = timeDifference(entry.occurredAt, candidate.occurredAt);
                if (difference <= PARTNER_WINDOW_MILLIS && difference < closestDifference) {
                    closest = candidate;
                    closestDifference = difference;
                }
            }
            if (closest != null) addUpdate(plan, usedTransactions, closest, entry, bankKey);
        }
        return plan;
    }

    /** Rows whose other financial semantics must not be overwritten by an import. */
    public static boolean canMark(MoneyTransaction transaction) {
        return transaction != null && !transaction.deleted && !transaction.internalTransfer
            && isEmpty(transaction.parentSyncId)
            && !MoneyTransaction.SPLIT_CATEGORY.equals(transaction.category)
            && !transaction.isSplitParent()
            && transaction.advancedAmount <= 0
            && isEmpty(transaction.reimbursementForSyncId)
            && !transaction.isPayable();
    }

    private static void addUpdate(Plan plan, Set<MoneyTransaction> used,
                                  MoneyTransaction transaction, StatementEntry entry,
                                  String bankKey) {
        plan.updates.add(new Update(transaction,
            InternalTransferDetector.accountFrom(entry, bankKey),
            InternalTransferDetector.accountTo(entry, bankKey)));
        used.add(transaction);
    }

    private static long timeDifference(long left, long right) {
        return (long) Math.abs((double) left - (double) right);
    }

    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static Set<MoneyTransaction> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    public static final class Plan {
        private final Set<StatementEntry> internalEntries = identityEntrySet();
        public final List<Update> updates = new ArrayList<>();

        public boolean isInternal(StatementEntry entry) {
            return internalEntries.contains(entry);
        }

        private static Set<StatementEntry> identityEntrySet() {
            return Collections.newSetFromMap(new IdentityHashMap<>());
        }
    }

    public static final class Update {
        public final MoneyTransaction transaction;
        public final String accountFrom;
        public final String accountTo;

        Update(MoneyTransaction transaction, String accountFrom, String accountTo) {
            this.transaction = transaction;
            this.accountFrom = accountFrom;
            this.accountTo = accountTo;
        }
    }
}
