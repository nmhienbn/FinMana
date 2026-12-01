package com.finmana.app.data.importer;

import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionType;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class InternalTransferPlannerTest {
    private static final long NOW = 1_700_000_000_000L;
    private static final long MINUTE = 60_000L;
    private static final Set<String> OWNERS = Collections.singleton("nguyen van a");

    @Test
    public void choosesClosestUnusedConfirmedCrossBankPartner() {
        StatementEntry entry = entry(TransactionType.EXPENSE, NOW, "NGUYEN VAN A");
        StatementEntry unconfirmed = entry(TransactionType.EXPENSE, NOW, "CONG TY ABC");
        MoneyTransaction secondClosest = transaction(TransactionType.INCOME,
            "com.vnpay.bidv", NOW + 2 * MINUTE);
        MoneyTransaction farther = transaction(TransactionType.INCOME,
            "statement.bidv", NOW + 9 * MINUTE);
        MoneyTransaction sameBank = transaction(TransactionType.INCOME,
            "com.mbmobile", NOW);
        MoneyTransaction arbitrarySource = transaction(TransactionType.INCOME,
            "example.other", NOW);
        MoneyTransaction sameDirection = transaction(TransactionType.EXPENSE,
            "com.vnpay.bidv", NOW);
        MoneyTransaction outsideWindow = transaction(TransactionType.INCOME,
            "com.vnpay.bidv", NOW + 11 * MINUTE);
        MoneyTransaction closest = transaction(TransactionType.INCOME,
            "com.vnpay.bidv", NOW + MINUTE);

        InternalTransferPlanner.Plan plan = InternalTransferPlanner.plan(
            Arrays.asList(entry, unconfirmed), Collections.emptyMap(),
            Arrays.asList(outsideWindow, farther, sameBank, arbitrarySource, sameDirection,
                secondClosest, closest), OWNERS, "mb");

        assertTrue(plan.isInternal(entry));
        assertFalse(plan.isInternal(unconfirmed));
        assertEquals(1, plan.updates.size());
        assertSame(closest, plan.updates.get(0).transaction);
        assertEquals("MB Bank", plan.updates.get(0).accountFrom);
        assertEquals("BIDV", plan.updates.get(0).accountTo);
    }

    @Test
    public void plansMatchedRowAndPartnerWithoutMutatingPreviewRows() {
        StatementEntry entry = entry(TransactionType.EXPENSE, NOW, "NGUYEN VAN A");
        MoneyTransaction matched = transaction(TransactionType.EXPENSE,
            "com.mbmobile", NOW);
        MoneyTransaction partner = transaction(TransactionType.INCOME,
            "com.vnpay.bidv", NOW + 3 * MINUTE);
        Map<StatementEntry, MoneyTransaction> matches = new IdentityHashMap<>();
        matches.put(entry, matched);

        InternalTransferPlanner.Plan plan = InternalTransferPlanner.plan(
            Collections.singletonList(entry), matches, Arrays.asList(matched, partner),
            OWNERS, "mb");

        assertEquals(2, plan.updates.size());
        assertSame(matched, plan.updates.get(0).transaction);
        assertSame(partner, plan.updates.get(1).transaction);
        assertFalse(matched.internalTransfer);
        assertFalse(partner.internalTransfer);
        assertEquals(0, matched.localRevision);
    }

    @Test
    public void neverReusesOnePartnerForMultipleEntries() {
        StatementEntry first = entry(TransactionType.EXPENSE, NOW, "NGUYEN VAN A");
        StatementEntry second = entry(TransactionType.EXPENSE, NOW + 4 * MINUTE,
            "NGUYEN VAN A");
        MoneyTransaction firstPartner = transaction(TransactionType.INCOME,
            "com.vnpay.bidv", NOW + MINUTE);
        MoneyTransaction secondPartner = transaction(TransactionType.INCOME,
            "com.vnpay.bidv", NOW + 5 * MINUTE);

        InternalTransferPlanner.Plan plan = InternalTransferPlanner.plan(
            Arrays.asList(first, second), Collections.emptyMap(),
            Arrays.asList(secondPartner, firstPartner), OWNERS, "mb");

        assertEquals(2, plan.updates.size());
        assertSame(firstPartner, plan.updates.get(0).transaction);
        assertSame(secondPartner, plan.updates.get(1).transaction);
    }

    @Test
    public void skipsProtectedTransactions() {
        MoneyTransaction alreadyInternal = transaction(TransactionType.INCOME, "statement.bidv", NOW);
        alreadyInternal.internalTransfer = true;
        MoneyTransaction child = transaction(TransactionType.INCOME, "statement.bidv", NOW);
        child.parentSyncId = "parent";
        MoneyTransaction splitParent = transaction(TransactionType.INCOME, "statement.bidv", NOW);
        splitParent.category = MoneyTransaction.SPLIT_CATEGORY;
        MoneyTransaction advance = transaction(TransactionType.EXPENSE, "statement.bidv", NOW);
        advance.advancedAmount = 1;
        MoneyTransaction repayment = transaction(TransactionType.INCOME, "statement.bidv", NOW);
        repayment.reimbursementForSyncId = "source";
        MoneyTransaction payable = transaction(TransactionType.INCOME, "statement.bidv", NOW);
        payable.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_LOAN;

        for (MoneyTransaction transaction : Arrays.asList(alreadyInternal, child, splitParent,
                advance, repayment, payable)) {
            assertFalse(InternalTransferPlanner.canMark(transaction));
        }
        assertTrue(InternalTransferPlanner.canMark(
            transaction(TransactionType.INCOME, "statement.bidv", NOW)));
    }

    private static StatementEntry entry(TransactionType type, long occurredAt,
                                        String counterparty) {
        StatementEntry entry = new StatementEntry();
        entry.type = type;
        entry.amount = 40_000;
        entry.occurredAt = occurredAt;
        entry.counterparty = counterparty;
        entry.counterpartyBank = "BIDV";
        return entry;
    }

    private static MoneyTransaction transaction(TransactionType type, String sourcePackage,
                                                long occurredAt) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.type = type;
        transaction.amount = 40_000;
        transaction.occurredAt = occurredAt;
        transaction.sourcePackage = sourcePackage;
        return transaction;
    }
}
