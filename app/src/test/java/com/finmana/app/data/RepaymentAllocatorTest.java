package com.finmana.app.data;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class RepaymentAllocatorTest {
    @Test
    public void uniqueExactRemainingDebtWinsEvenWhenItIsNotOldest() {
        RepaymentAllocator.OpenDebt oldDebt = debt("old", 10, 50);
        RepaymentAllocator.OpenDebt exactDebt = debt("exact", 20, 100);
        RepaymentAllocator.OpenDebt otherDebt = debt("other", 30, 200);

        RepaymentAllocator.Result result = RepaymentAllocator.allocate(
            TransactionType.INCOME, 100, Arrays.asList(oldDebt, exactDebt, otherDebt));

        assertAllocation(result, 100, 0, "exact", 100);
    }

    @Test
    public void singleDebtReceivesPaymentOrOnlyItsRemainingBalance() {
        RepaymentAllocator.Result exact = RepaymentAllocator.allocate(
            TransactionType.EXPENSE, 100,
            Collections.singletonList(debt("payable", 10, 100)));
        assertAllocation(exact, 100, 0, "payable", 100);

        RepaymentAllocator.Result overpayment = RepaymentAllocator.allocate(
            TransactionType.EXPENSE, 130,
            Collections.singletonList(debt("payable", 10, 100)));
        assertAllocation(overpayment, 100, 30, "payable", 100);
        assertTrue(overpayment.excess >= 0);
    }

    @Test
    public void fifoSpansOldestDebtsWithoutChangingInputOrderOrOverallocating() {
        List<RepaymentAllocator.OpenDebt> debts = new ArrayList<>(Arrays.asList(
            debt("newest", 30, 70), debt("oldest", 10, 50), debt("middle", 20, 40)));
        List<RepaymentAllocator.OpenDebt> originalOrder = new ArrayList<>(debts);

        RepaymentAllocator.Result result = RepaymentAllocator.allocate(
            TransactionType.INCOME, 110, debts);

        assertEquals(Arrays.asList("newest", "oldest", "middle"), originalIds(originalOrder));
        assertEquals(Arrays.asList("newest", "oldest", "middle"), originalIds(debts));
        assertEquals(3, result.allocations.size());
        assertEquals("oldest", result.allocations.get(0).targetSyncId);
        assertEquals(50, result.allocations.get(0).allocatedAmount);
        assertEquals("middle", result.allocations.get(1).targetSyncId);
        assertEquals(40, result.allocations.get(1).allocatedAmount);
        assertEquals("newest", result.allocations.get(2).targetSyncId);
        assertEquals(20, result.allocations.get(2).allocatedAmount);
        assertEquals(110, result.allocatedAmount);
        assertEquals(0, result.excess);
    }

    @Test
    public void excessIsUnallocatedOrdinaryMoneyAndNeverNegative() {
        RepaymentAllocator.Result result = RepaymentAllocator.allocate(
            TransactionType.INCOME, 500,
            Arrays.asList(debt("one", 10, 40), debt("two", 20, 60)));
        assertEquals(100, result.allocatedAmount);
        assertEquals(400, result.excessAmount);
        assertEquals(400, result.excess);

        RepaymentAllocator.Result noDebts = RepaymentAllocator.allocate(
            TransactionType.EXPENSE, 125, Collections.emptyList());
        assertTrue(noDebts.allocations.isEmpty());
        assertEquals(0, noDebts.allocatedAmount);
        assertEquals(125, noDebts.excess);
    }

    @Test
    public void multipleExactMatchesFallBackToOldestFirst() {
        RepaymentAllocator.Result result = RepaymentAllocator.allocate(
            TransactionType.INCOME, 50,
            Arrays.asList(debt("new", 20, 50), debt("old", 10, 50)));
        assertAllocation(result, 50, 0, "old", 50);
    }

    @Test
    public void selectedTargetsUseOnlyThoseIdsButRemainOldestFirst() {
        List<RepaymentAllocator.OpenDebt> debts = Arrays.asList(
            debt("one", 10, 50), debt("two", 20, 60), debt("three", 30, 70));
        RepaymentAllocator.Result result = RepaymentAllocator.allocateSelected(
            TransactionType.EXPENSE, 80, debts, Arrays.asList("three", "one"));
        assertEquals(2, result.allocations.size());
        assertEquals("one", result.allocations.get(0).targetSyncId);
        assertEquals(50, result.allocations.get(0).amount);
        assertEquals("three", result.allocations.get(1).targetSyncId);
        assertEquals(30, result.allocations.get(1).amount);
        assertEquals(0, result.excess);
    }

    @Test
    public void manualAllocationCapsAtRemainingAndLeavesDifferenceAsExcess() {
        List<RepaymentAllocator.OpenDebt> debts = Collections.singletonList(
            debt("manual", 10, 100));
        RepaymentAllocator.Result result = RepaymentAllocator.allocateManual(
            TransactionType.INCOME, 90, debts,
            Collections.singletonList(new RepaymentAllocator.Allocation("manual", 70)));
        assertAllocation(result, 70, 20, "manual", 70);

        assertAllocationFails(() -> RepaymentAllocator.allocateManual(
            TransactionType.INCOME, 150, debts,
            Collections.singletonList(new RepaymentAllocator.Allocation("manual", 101))));
        assertAllocationFails(() -> RepaymentAllocator.allocateSelected(
            TransactionType.INCOME, 50, debts, Collections.singletonList("missing")));
    }

    @Test
    public void directionAndPaymentValidationRejectNullAndNonPositiveValues() {
        List<RepaymentAllocator.OpenDebt> debts = Collections.singletonList(debt("x", 1, 10));
        assertAllocationFails(() -> RepaymentAllocator.allocate(null, 10, debts));
        assertAllocationFails(() -> RepaymentAllocator.allocate(TransactionType.INCOME, 0, debts));
        assertAllocationFails(() -> RepaymentAllocator.allocate(TransactionType.EXPENSE, -1, debts));
    }

    @Test
    public void receivableOpenDebtUsesAdvanceMinusIncomingRepayments() {
        MoneyTransaction advance = receivable("advance", "An", 10, 300, 200);
        List<MoneyTransaction> all = new ArrayList<>();
        all.add(advance);
        all.add(repayment("r1", TransactionType.INCOME, "advance", 50));
        MoneyTransaction deleted = repayment("r2", TransactionType.INCOME, "advance", 50);
        deleted.deleted = true;
        all.add(deleted);

        RepaymentAllocator.OpenDebt open = RepaymentAllocator.openDebt(
            advance, all, TransactionType.INCOME);
        assertEquals("advance", open.syncId);
        assertEquals(150, open.remainingAmount);
        assertNull(RepaymentAllocator.openDebt(advance, all, TransactionType.EXPENSE));

        all.add(repayment("r3", TransactionType.INCOME, "advance", 150));
        assertNull(RepaymentAllocator.openDebt(advance, all, TransactionType.INCOME));
    }

    @Test
    public void receivableLoanIsIncludedInIncomingRepaymentOptionsAndAllocation() {
        MoneyTransaction loan = receivable("receivable-loan", "NGUYEN VAN A", 10, 300, 300);
        loan.debtKind = MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN;
        List<MoneyTransaction> all = new ArrayList<>();
        all.add(loan);
        all.add(repayment("incoming-repayment", TransactionType.INCOME, "receivable-loan", 100));

        RepaymentAllocator.OpenDebt open = RepaymentAllocator.openDebt(
            loan, all, TransactionType.INCOME);
        assertEquals(200, open.remainingAmount);
        assertEquals(1, RepaymentAllocator.openDebts(TransactionType.INCOME, all).size());
        RepaymentAllocator.Result result = RepaymentAllocator.allocate(
            TransactionType.INCOME, 200, RepaymentAllocator.openDebts(TransactionType.INCOME, all));
        assertAllocation(result, 200, 0, "receivable-loan", 200);
    }

    @Test
    public void payableOpenDebtsSupportLoansAndPaidForMeWithOutgoingRepayments() {
        MoneyTransaction loan = source("loan", TransactionType.INCOME, 200, "Bình", 10);
        loan.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_LOAN;
        MoneyTransaction paidForMe = source("paid", TransactionType.EXPENSE, 80, "Bình", 20);
        paidForMe.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_PAID_FOR_ME;
        MoneyTransaction ordinary = source("ordinary", TransactionType.EXPENSE, 900, "", 30);
        List<MoneyTransaction> all = new ArrayList<>(Arrays.asList(loan, paidForMe, ordinary,
            repayment("loan-payment", TransactionType.EXPENSE, "loan", 50)));

        RepaymentAllocator.OpenDebt openLoan = RepaymentAllocator.openDebt(
            loan, all, TransactionType.EXPENSE);
        RepaymentAllocator.OpenDebt openPaid = RepaymentAllocator.openDebt(
            paidForMe, all, TransactionType.EXPENSE);
        assertEquals(150, openLoan.remainingAmount);
        assertEquals(80, openPaid.remainingAmount);
        assertNull(RepaymentAllocator.openDebt(ordinary, all, TransactionType.EXPENSE));
        assertNull(RepaymentAllocator.openDebt(loan, all, TransactionType.INCOME));
        assertEquals(2, RepaymentAllocator.openDebts(TransactionType.EXPENSE, all).size());
    }

    @Test
    public void suggestionMatchesCounterpartyAndChoosesMostRecentPerson() {
        MoneyTransaction oldMinh = receivable("minh-old", "nguyen van minh", 10, 50, 50);
        MoneyTransaction newMinh = receivable("minh-new", "NGUYỄN   VĂN MINH", 30, 70, 70);
        MoneyTransaction joinedMinh = receivable("minh-joined", "Lan, Nguyễn Văn Minh", 20, 20, 20);
        MoneyTransaction binh = receivable("binh", "Trần Bình", 40, 90, 90);
        MoneyTransaction tranMinh = receivable("tran-minh", "Trần Minh", 25, 10, 10);
        List<MoneyTransaction> all = Arrays.asList(oldMinh, newMinh, joinedMinh, binh, tranMinh);

        RepaymentAllocator.MatchSuggestion suggestion = RepaymentAllocator.suggestMatch(
            "minh", TransactionType.INCOME, all);

        assertEquals("NGUYỄN VĂN MINH", suggestion.counterparty);
        assertEquals(140, suggestion.totalRemaining);
        assertEquals(Arrays.asList("minh-old", "minh-joined", "minh-new"),
            openIds(suggestion.openDebts));
        assertNull(RepaymentAllocator.suggestMatch("Không ai", TransactionType.INCOME, all));
    }

    @Test
    public void suggestionCanMatchOnePersonInsideLegacyJoinedPartyNames() {
        MoneyTransaction joined = receivable("joined", "An; Nguyễn Văn Bình", 20, 100, 100);
        MoneyTransaction older = receivable("older", "binh", 10, 50, 50);
        List<MoneyTransaction> all = Arrays.asList(joined, older);

        RepaymentAllocator.MatchSuggestion suggestion = RepaymentAllocator.suggestMatch(
            "NGUYEN VAN BINH", TransactionType.INCOME, all);
        assertEquals("Nguyễn Văn Bình", suggestion.counterparty);
        assertEquals(Arrays.asList("older", "joined"), openIds(suggestion.openDebts));
        assertEquals(150, suggestion.totalRemaining);
    }

    private static RepaymentAllocator.OpenDebt debt(String id, long occurredAt, long remaining) {
        return new RepaymentAllocator.OpenDebt(id, "An", occurredAt, remaining);
    }

    private static MoneyTransaction source(String id, TransactionType type, long amount,
                                           String party, long occurredAt) {
        MoneyTransaction result = new MoneyTransaction();
        result.syncId = id;
        result.type = type;
        result.amount = amount;
        result.debtParty = party;
        result.occurredAt = occurredAt;
        result.debtKind = MoneyTransaction.DEBT_KIND_NONE;
        return result;
    }

    private static MoneyTransaction receivable(String id, String party, long occurredAt,
                                                long amount, long advanced) {
        MoneyTransaction result = source(id, TransactionType.EXPENSE, amount, party, occurredAt);
        result.advancedAmount = advanced;
        return result;
    }

    private static MoneyTransaction repayment(String id, TransactionType type,
                                               String target, long amount) {
        MoneyTransaction result = source(id, type, amount, "", 100);
        result.reimbursementForSyncId = target;
        return result;
    }

    private static List<String> originalIds(List<RepaymentAllocator.OpenDebt> debts) {
        return openIds(debts);
    }

    private static List<String> openIds(List<RepaymentAllocator.OpenDebt> debts) {
        List<String> ids = new ArrayList<>();
        for (RepaymentAllocator.OpenDebt debt : debts) ids.add(debt.syncId);
        return ids;
    }

    private static void assertAllocation(RepaymentAllocator.Result result,
                                         long allocatedAmount, long excess,
                                         String target, long amount) {
        assertEquals(1, result.allocations.size());
        assertEquals(target, result.allocations.get(0).targetSyncId);
        assertEquals(amount, result.allocations.get(0).allocatedAmount);
        assertEquals(amount, result.allocations.get(0).amount);
        assertEquals(allocatedAmount, result.allocatedAmount);
        assertEquals(excess, result.excess);
    }

    private static void assertAllocationFails(Runnable action) {
        try {
            action.run();
            fail("Expected invalid allocation to be rejected");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }
}
