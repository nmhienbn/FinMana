package com.finmana.app.data.importer;

import com.finmana.app.data.MoneyTransaction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reconciles parsed entries with notification transactions and prior imports. */
public final class StatementMatcher {
    /**
     * Matching passes, each pairing the closest times first and only among what earlier
     * passes left. Notifications for incoming transfers can lag the statement by up to an
     * hour, monthly interest is booked around 01:00 but notified hours later, and a
     * notification backlog can be captured a day or more late. Every bank movement is on
     * the statement, so a notification row still unmatched after the tight passes is
     * almost always the same movement with a shifted time.
     */
    private static final long[] MATCH_WINDOWS_MILLIS = {
        10 * 60 * 1000L, 3 * 60 * 60 * 1000L, 48 * 60 * 60 * 1000L};

    private StatementMatcher() {
    }

    public static MatchResult match(List<StatementEntry> entries,
                                    List<MoneyTransaction> existing,
                                    String bankPackage, String bankKey) {
        MatchResult result = new MatchResult();
        if (entries == null || entries.isEmpty()) return result;

        Set<String> importedFingerprints = new HashSet<>();
        List<MoneyTransaction> candidates = new ArrayList<>();
        if (existing != null) {
            for (MoneyTransaction transaction : existing) {
                if (transaction == null || transaction.deleted) continue;
                importedFingerprints.add(transaction.fingerprint);
                if ((transaction.parentSyncId == null || transaction.parentSyncId.isEmpty())
                        && (bankPackage == null || bankPackage.equals(transaction.sourcePackage))) {
                    candidates.add(transaction);
                }
            }
        }

        int size = entries.size();
        boolean[] imported = new boolean[size];
        for (int i = 0; i < size; i++) {
            StatementEntry entry = entries.get(i);
            imported[i] = entry != null
                && importedFingerprints.contains(fingerprint(bankKey, entry));
        }

        boolean[] matchedEntries = new boolean[size];
        boolean[] matchedTransactions = new boolean[candidates.size()];
        for (long window : MATCH_WINDOWS_MILLIS) {
            List<Pair> pairs = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                StatementEntry entry = entries.get(i);
                if (entry == null || imported[i] || matchedEntries[i]) continue;
                for (int j = 0; j < candidates.size(); j++) {
                    if (matchedTransactions[j]) continue;
                    MoneyTransaction transaction = candidates.get(j);
                    if (entry.type != transaction.type || entry.amount != transaction.amount) {
                        continue;
                    }
                    long difference = timeDifference(entry.occurredAt, transaction.occurredAt);
                    if (difference <= window) pairs.add(new Pair(i, j, difference));
                }
            }
            Collections.sort(pairs, PAIR_ORDER);
            for (Pair pair : pairs) {
                if (matchedEntries[pair.entryIndex]
                        || matchedTransactions[pair.transactionIndex]) {
                    continue;
                }
                matchedEntries[pair.entryIndex] = true;
                matchedTransactions[pair.transactionIndex] = true;
                result.matchedTransactions.put(entries.get(pair.entryIndex),
                    candidates.get(pair.transactionIndex));
            }
        }

        for (int i = 0; i < size; i++) {
            StatementEntry entry = entries.get(i);
            if (entry == null) continue;
            if (imported[i]) {
                result.alreadyImported.add(entry);
            } else if (matchedEntries[i]) {
                result.matched.add(entry);
            } else {
                result.toInsert.add(entry);
            }
        }
        return result;
    }

    public static String fingerprint(String bankKey, StatementEntry entry) {
        return "stmt:" + bankKey + ":" + entry.reference + ":" + entry.type + ":"
            + entry.amount + ":" + entry.occurredAt;
    }

    private static final Comparator<Pair> PAIR_ORDER = (left, right) -> {
        int byDifference = Long.compare(left.difference, right.difference);
        if (byDifference != 0) return byDifference;
        int byEntry = Integer.compare(left.entryIndex, right.entryIndex);
        return byEntry != 0 ? byEntry
            : Integer.compare(left.transactionIndex, right.transactionIndex);
    };

    private static long timeDifference(long left, long right) {
        // Convert before subtracting so extreme timestamps cannot overflow a long.
        return (long) Math.abs((double) left - (double) right);
    }

    private static final class Pair {
        final int entryIndex;
        final int transactionIndex;
        final long difference;

        Pair(int entryIndex, int transactionIndex, long difference) {
            this.entryIndex = entryIndex;
            this.transactionIndex = transactionIndex;
            this.difference = difference;
        }
    }

    public static class MatchResult {
        public final List<StatementEntry> matched = new ArrayList<>();
        public final List<StatementEntry> toInsert = new ArrayList<>();
        public final List<StatementEntry> alreadyImported = new ArrayList<>();
        /** Identity-keyed because statement entries have no value-equality contract. */
        public final Map<StatementEntry, MoneyTransaction> matchedTransactions =
            new IdentityHashMap<>();
    }
}
