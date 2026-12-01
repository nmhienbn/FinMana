package com.finmana.app.data.importer;

import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionType;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StatementMatcherTest {
    private static final long NOW = 1_700_000_000_000L;
    private static final String MB_PACKAGE = "com.mbmobile";

    @Test
    public void matchesWithinTenMinutesAndFiltersNotificationPackage() {
        StatementEntry near = entry("near", TransactionType.EXPENSE, 40_000, NOW);
        StatementEntry outside = entry("outside", TransactionType.EXPENSE, 40_000, NOW);
        MoneyTransaction sameBank = transaction(near, MB_PACKAGE, NOW + 600_000);
        MoneyTransaction otherBank = transaction(outside, "other.package", NOW);

        StatementMatcher.MatchResult result = StatementMatcher.match(
            Arrays.asList(near, outside), Arrays.asList(sameBank, otherBank), MB_PACKAGE, "mb");

        assertEquals(Collections.singletonList(near), result.matched);
        assertEquals(Collections.singletonList(outside), result.toInsert);
        assertTrue(result.alreadyImported.isEmpty());
        assertEquals(1, result.matchedTransactions.size());
        assertSame(sameBank, result.matchedTransactions.get(near));

        StatementMatcher.MatchResult anyPackage = StatementMatcher.match(
            Collections.singletonList(outside), Collections.singletonList(otherBank), null, "other");
        assertEquals(Collections.singletonList(outside), anyPackage.matched);
        assertTrue(anyPackage.toInsert.isEmpty());
    }

    @Test
    public void greedyMatchingUsesEachTransactionOnlyOnce() {
        StatementEntry first = entry("first", TransactionType.INCOME, 5_000, NOW);
        StatementEntry second = entry("second", TransactionType.INCOME, 5_000, NOW + 100_000);
        MoneyTransaction candidate = transaction(second, MB_PACKAGE, NOW + 90_000);

        StatementMatcher.MatchResult result = StatementMatcher.match(
            Arrays.asList(first, second), Collections.singletonList(candidate), MB_PACKAGE, "mb");

        assertEquals(Collections.singletonList(second), result.matched);
        assertEquals(Collections.singletonList(first), result.toInsert);
    }

    @Test
    public void alreadyImportedEntryDoesNotAlsoMatchOrInsert() {
        StatementEntry entry = entry("same", TransactionType.EXPENSE, 40_000, NOW);
        MoneyTransaction existing = transaction(entry, MB_PACKAGE, NOW);
        existing.fingerprint = StatementMatcher.fingerprint("mb", entry);

        StatementMatcher.MatchResult result = StatementMatcher.match(
            Collections.singletonList(entry), Collections.singletonList(existing), MB_PACKAGE, "mb");

        assertEquals(Collections.singletonList(entry), result.alreadyImported);
        assertTrue(result.matched.isEmpty());
        assertTrue(result.toInsert.isEmpty());
        assertEquals("stmt:mb:same:EXPENSE:40000:" + NOW, existing.fingerprint);
    }

    @Test
    public void skipsDeletedAndSplitChildTransactions() {
        StatementEntry entry = entry("only", TransactionType.EXPENSE, 40_000, NOW);
        MoneyTransaction deleted = transaction(entry, MB_PACKAGE, NOW);
        deleted.deleted = true;
        MoneyTransaction child = transaction(entry, MB_PACKAGE, NOW);
        child.parentSyncId = "parent";

        StatementMatcher.MatchResult result = StatementMatcher.match(
            Collections.singletonList(entry), Arrays.asList(deleted, child), MB_PACKAGE, "mb");

        assertEquals(Collections.singletonList(entry), result.toInsert);
        assertTrue(result.matched.isEmpty());
        assertTrue(result.alreadyImported.isEmpty());
    }

    @Test
    public void lateNotificationMatchesInWiderPassAfterTightPass() {
        long minute = 60_000L;
        StatementEntry tight = entry("tight", TransactionType.INCOME, 100_000, NOW);
        StatementEntry late = entry("late", TransactionType.INCOME, 100_000, NOW + 30 * minute);
        StatementEntry tooFar = entry("far", TransactionType.INCOME, 7_000, NOW);
        // The notification 25 minutes after "tight" must not steal it from the 2-minute one.
        MoneyTransaction twoMinutes = transaction(tight, MB_PACKAGE, NOW + 2 * minute);
        MoneyTransaction delayed = transaction(late, MB_PACKAGE, NOW + 25 * minute + 40 * minute);
        MoneyTransaction farAway = transaction(tooFar, MB_PACKAGE, NOW + 3 * 24 * 60 * minute);

        StatementMatcher.MatchResult result = StatementMatcher.match(
            Arrays.asList(tight, late, tooFar), Arrays.asList(delayed, twoMinutes, farAway),
            MB_PACKAGE, "mb");

        assertEquals(Arrays.asList(tight, late), result.matched);
        assertEquals(Collections.singletonList(tooFar), result.toInsert);
    }

    private static StatementEntry entry(String reference, TransactionType type,
                                        long amount, long occurredAt) {
        StatementEntry entry = new StatementEntry();
        entry.reference = reference;
        entry.type = type;
        entry.amount = amount;
        entry.occurredAt = occurredAt;
        entry.description = "NGUYEN VAN A";
        entry.counterparty = "0000000000";
        return entry;
    }

    private static MoneyTransaction transaction(StatementEntry entry, String sourcePackage,
                                                long occurredAt) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.type = entry.type;
        transaction.amount = entry.amount;
        transaction.occurredAt = occurredAt;
        transaction.sourcePackage = sourcePackage;
        return transaction;
    }
}
