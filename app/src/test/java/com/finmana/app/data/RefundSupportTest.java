package com.finmana.app.data;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class RefundSupportTest {
    private static final long DAY = 86_400_000L;
    private static final long REFUND_DATE = 100 * DAY;

    @Test
    public void fullPartialAndOverRefundReducePersonalExpenseAndExposeOnlyExcessIncome() {
        MoneyTransaction purchase = purchase("purchase", 450_000, 80 * DAY);
        MoneyTransaction partial = refund("partial", purchase, 200_000, 90 * DAY);
        MoneyTransaction full = refund("full", purchase, 250_000, 91 * DAY);
        MoneyTransaction over = refund("over", purchase, 100_000, 92 * DAY);
        List<MoneyTransaction> all = new ArrayList<>(Arrays.asList(purchase, partial, full, over));

        purchase.refundedAmount = 200_000;
        assertEquals(250_000, purchase.personalExpenseAmount());
        assertEquals(0, FinanceCalculator.incomeForReport(partial, all));
        purchase.refundedAmount = 450_000;
        assertEquals(0, purchase.personalExpenseAmount());
        assertEquals(0, FinanceCalculator.incomeForReport(full, all));
        assertEquals(100_000, FinanceCalculator.incomeForReport(over, all));

        purchase.advancedAmount = 100_000;
        purchase.splitTotal = 50_000;
        purchase.refundedAmount = 300_000;
        assertEquals(0, purchase.personalExpenseAmount());
    }

    @Test
    public void recomputeCapsRefundsIgnoresDeletedRowsAndReturnsOnlyChangedPurchases() {
        MoneyTransaction purchase = purchase("purchase", 450_000, 80 * DAY);
        MoneyTransaction partial = refund("partial", purchase, 200_000, 90 * DAY);
        MoneyTransaction deleted = refund("deleted", purchase, 300_000, 91 * DAY);
        deleted.deleted = true;
        MoneyTransaction ordinaryRepayment = refund("repayment", purchase, 100_000, 92 * DAY);
        ordinaryRepayment.debtKind = MoneyTransaction.DEBT_KIND_NONE;
        MoneyTransaction unrelated = purchase("other", 50_000, 80 * DAY);
        List<MoneyTransaction> all = new ArrayList<>(
            Arrays.asList(purchase, partial, deleted, ordinaryRepayment, unrelated));

        List<MoneyTransaction> changed = RefundSupport.recompute(all);
        assertEquals(Collections.singletonList(purchase), changed);
        assertEquals(200_000, purchase.refundedAmount);
        assertEquals(250_000, purchase.personalExpenseAmount());
        assertEquals(0, unrelated.refundedAmount);

        partial.amount = 500_000;
        RefundSupport.recompute(all);
        assertEquals(450_000, purchase.refundedAmount);
        assertEquals(0, purchase.personalExpenseAmount());
    }

    @Test
    public void refundNeverCountsAsDebtRepaymentOrChangesOpenDebts() {
        MoneyTransaction purchase = purchase("purchase", 300_000, 80 * DAY);
        purchase.advancedAmount = 100_000;
        MoneyTransaction refund = refund("refund", purchase, 100_000, 90 * DAY);
        List<MoneyTransaction> all = Arrays.asList(purchase, refund);

        assertTrue(refund.isReimbursement());
        assertFalse(refund.isRepayment());
        assertEquals(0, FinanceCalculator.repaidAmount(purchase, all));
        assertEquals(0, FinanceCalculator.repaidAmount(purchase.syncId, all));
        assertEquals(100_000, FinanceCalculator.remainingDebt(purchase, all));
        RepaymentAllocator.OpenDebt open = RepaymentAllocator.openDebt(
            purchase, all, TransactionType.INCOME);
        assertEquals(100_000, open.remainingAmount);
    }

    @Test
    public void candidatesAllowSplitPartsButRejectTransfersRepaymentsAndSplitParents() {
        MoneyTransaction exact = purchase("exact", 450_000, REFUND_DATE - 20 * DAY);
        MoneyTransaction larger = purchase("larger", 500_000, REFUND_DATE - DAY);
        MoneyTransaction closeSmaller = purchase("smaller", 440_000, REFUND_DATE - 2 * DAY);
        MoneyTransaction oldExact = purchase("old-exact", 450_000, REFUND_DATE - 70 * DAY);
        MoneyTransaction tooOld = purchase("too-old", 450_000, REFUND_DATE - 91 * DAY);
        MoneyTransaction transfer = purchase("transfer", 450_000, REFUND_DATE - DAY);
        transfer.internalTransfer = true;
        MoneyTransaction repayment = purchase("repayment", 450_000, REFUND_DATE - DAY);
        repayment.reimbursementForSyncId = "debt";
        MoneyTransaction parent = purchase("parent", 450_000, REFUND_DATE - DAY);
        parent.splitTotal = parent.amount;
        MoneyTransaction part = purchase("part", 450_000, REFUND_DATE - 3 * DAY);
        part.parentSyncId = "parent";
        MoneyTransaction deleted = purchase("deleted", 450_000, REFUND_DATE - DAY);
        deleted.deleted = true;

        List<MoneyTransaction> candidates = RefundSupport.candidates(450_000, REFUND_DATE,
            Arrays.asList(larger, closeSmaller, oldExact, exact, tooOld, transfer,
                repayment, parent, part, deleted));

        assertEquals(Arrays.asList("part", "exact", "old-exact", "larger", "smaller"),
            syncIds(candidates));
    }

    @Test
    public void exactAmountCandidatesSortByDateProximityAfterAmountCloseness() {
        MoneyTransaction exactFar = purchase("exact-far", 450_000, REFUND_DATE - 50 * DAY);
        MoneyTransaction exactNear = purchase("exact-near", 450_000, REFUND_DATE - 5 * DAY);
        MoneyTransaction largerNear = purchase("larger-near", 460_000, REFUND_DATE - DAY);
        MoneyTransaction smallerNear = purchase("smaller-near", 449_000, REFUND_DATE - DAY);

        assertEquals(Arrays.asList("exact-near", "exact-far", "larger-near", "smaller-near"),
            syncIds(RefundSupport.candidates(450_000, REFUND_DATE,
                Arrays.asList(exactFar, smallerNear, largerNear, exactNear))));
    }

    @Test
    public void keywordsAreCaseAndDiacriticInsensitiveAndSuggestionsRequireExactRecentPurchase() {
        assertTrue(RefundSupport.hasRefundKeyword("HOÀN TIỀN Shop ABC"));
        assertTrue(RefundSupport.hasRefundKeyword("Nhận hoan tien\nShop ABC"));
        assertTrue(RefundSupport.hasRefundKeyword("Card REFUND"));
        assertTrue(RefundSupport.hasRefundKeyword("Hoàn trả đơn hàng"));
        assertFalse(RefundSupport.hasRefundKeyword("Lương tháng"));

        MoneyTransaction match = purchase("match", 450_000, REFUND_DATE - 50 * DAY);
        MoneyTransaction older = purchase("older", 450_000, REFUND_DATE - 61 * DAY);
        MoneyTransaction otherAmount = purchase("other", 400_000, REFUND_DATE - DAY);
        MoneyTransaction suggestion = RefundSupport.suggestPurchase(
            "Hoàn tiền Shop ABC", 450_000, REFUND_DATE,
            Arrays.asList(otherAmount, older, match));
        assertSame(match, suggestion);
        assertNull(RefundSupport.suggestPurchase("Hoàn tiền Shop ABC", 999_000,
            REFUND_DATE, Arrays.asList(match, otherAmount)));
        assertNull(RefundSupport.suggestPurchase("Lương", 450_000, REFUND_DATE,
            Collections.singletonList(match)));
    }

    private static MoneyTransaction purchase(String syncId, long amount, long occurredAt) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.syncId = syncId;
        transaction.type = TransactionType.EXPENSE;
        transaction.amount = amount;
        transaction.occurredAt = occurredAt;
        transaction.note = "Shop ABC";
        return transaction;
    }

    private static MoneyTransaction refund(String syncId, MoneyTransaction purchase,
                                           long amount, long occurredAt) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.syncId = syncId;
        transaction.type = TransactionType.INCOME;
        transaction.amount = amount;
        transaction.occurredAt = occurredAt;
        transaction.reimbursementForSyncId = purchase.syncId;
        transaction.debtKind = MoneyTransaction.DEBT_KIND_REFUND;
        return transaction;
    }

    private static List<String> syncIds(List<MoneyTransaction> transactions) {
        List<String> result = new ArrayList<>();
        for (MoneyTransaction transaction : transactions) result.add(transaction.syncId);
        return result;
    }
}
