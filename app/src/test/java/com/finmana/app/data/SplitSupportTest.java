package com.finmana.app.data;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SplitSupportTest {
    @Test
    public void groupingAndTopLevelExcludeDeletedAndSortParts() {
        MoneyTransaction parent = parent("p", 100_000);
        MoneyTransaction second = part("p", "s2", 2, 60_000);
        MoneyTransaction first = part("p", "s1", 1, 40_000);
        MoneyTransaction deleted = part("p", "deleted", 0, 1);
        deleted.deleted = true;
        MoneyTransaction ordinary = transaction("ordinary", 20_000);
        MoneyTransaction removedOrdinary = transaction("removed", 30_000);
        removedOrdinary.deleted = true;

        List<MoneyTransaction> all = Arrays.asList(second, parent, deleted, first,
            ordinary, removedOrdinary);
        Map<String, List<MoneyTransaction>> grouped = SplitSupport.partsByParent(all);
        assertEquals(Arrays.asList(first, second), grouped.get("p"));
        assertEquals(Arrays.asList(parent, ordinary), SplitSupport.topLevel(all));
    }

    @Test
    public void noteCategoryAndQueryFiltersLookAtSplitParts() {
        MoneyTransaction parent = parent("p", 100_000);
        parent.note = "parent note";
        parent.sourceName = "Momo";
        parent.rawNotification = "Dinner 100000";
        MoneyTransaction food = part("p", "food", 1, 40_000);
        food.category = "Ăn uống";
        food.note = "Cà phê";
        MoneyTransaction travel = part("p", "travel", 2, 60_000);
        travel.category = "Chưa phân loại";
        travel.note = "  ";
        List<MoneyTransaction> parts = Arrays.asList(food, travel);

        assertTrue(SplitSupport.needsNote(parent, parts));
        travel.note = "Xe";
        assertFalse(SplitSupport.needsNote(parent, parts));
        assertTrue(SplitSupport.matchesCategory(parent, parts, "ăn uống"));
        assertTrue(SplitSupport.isUncategorized(parent, parts));
        assertTrue(SplitSupport.matchesQuery(parent, parts, "cà PH", ""));
        assertTrue(SplitSupport.matchesQuery(parent, parts, "60000", "60000"));
        assertTrue(SplitSupport.matchesQuery(parent, parts, "momo", ""));
        assertTrue(SplitSupport.matchesQuery(parent, parts, "100.000", "100000"));
        assertFalse(SplitSupport.matchesQuery(parent, parts, "không thấy", ""));
    }

    @Test
    public void categoryPromptsExcludeMissingDeletedAndInternalRows() {
        assertFalse(SplitSupport.needsCategory(null, null));

        MoneyTransaction tx = transaction("ordinary", 20_000);
        assertFalse(SplitSupport.needsCategory(tx, null));
        tx.category = null;
        assertTrue(SplitSupport.needsCategory(tx, null));
        tx.category = "  chưa phân loại  ";
        assertTrue(SplitSupport.needsCategory(tx, null));
        tx.category = " \t ";
        assertTrue(SplitSupport.needsCategory(tx, null));
        tx.deleted = true;
        assertFalse(SplitSupport.needsCategory(tx, null));
        tx.deleted = false;
        tx.internalTransfer = true;
        assertFalse(SplitSupport.needsCategory(tx, null));
    }

    @Test
    public void categoryPromptsForSplitsOnlyCheckActiveParts() {
        MoneyTransaction parent = parent("p", 100_000);
        parent.category = "";
        MoneyTransaction categorized = part("p", "food", 1, 40_000);
        categorized.category = "Ăn uống";
        MoneyTransaction uncategorized = part("p", "other", 2, 60_000);
        uncategorized.category = null;

        assertFalse(SplitSupport.needsCategory(parent, null));
        assertFalse(SplitSupport.needsCategory(parent, Collections.singletonList(categorized)));
        assertTrue(SplitSupport.needsCategory(parent, Arrays.asList(categorized, uncategorized)));

        uncategorized.deleted = true;
        assertFalse(SplitSupport.needsCategory(parent, Arrays.asList(categorized, uncategorized)));
        uncategorized.deleted = false;
        uncategorized.category = " CHƯA PHÂN LOẠI ";
        assertTrue(SplitSupport.needsCategory(parent, Arrays.asList(categorized, uncategorized)));

        parent.internalTransfer = true;
        assertFalse(SplitSupport.needsCategory(parent, Arrays.asList(categorized, uncategorized)));
        parent.internalTransfer = false;
        parent.deleted = true;
        assertFalse(SplitSupport.needsCategory(parent, Arrays.asList(categorized, uncategorized)));
    }

    @Test
    public void displayAndAmountHelpersPreserveTheWholeSplitTotal() {
        MoneyTransaction parent = parent("p", 100_000);
        List<MoneyTransaction> parts = Arrays.asList(
            part("p", "s1", 1, 40_000), part("p", "s2", 2, 60_000));
        assertEquals(100_000, SplitSupport.displayNet(parent, parts));
        assertEquals(40_000, SplitSupport.remaining(100_000,
            Arrays.asList(20_000L, 40_000L)));
        assertEquals(100_000, SplitSupport.remaining(450_000,
            Arrays.asList(200_000L, 150_000L)));
        assertEquals(Arrays.asList(20_000L, 50_000L, 30_000L),
            SplitSupport.autoFillLast(100_000, Arrays.asList(20_000L, 50_000L, 0L)));
        assertEquals(Arrays.asList(33L, 33L, 34L), SplitSupport.splitEvenly(100, 3));
        assertEquals(Arrays.asList(33_333L, 33_333L, 33_334L),
            SplitSupport.splitEvenly(100_000, 3));
    }

    @Test
    public void validationReportsInvalidCountsAmountsAndAllocation() {
        assertEquals(SplitSupport.ValidationError.TOO_FEW_PARTS,
            SplitSupport.validate(100, Collections.singletonList(100L)));
        List<Long> tooMany = new ArrayList<>(Collections.nCopies(21, 1L));
        assertEquals(SplitSupport.ValidationError.TOO_MANY,
            SplitSupport.validate(21, tooMany));
        assertEquals(SplitSupport.ValidationError.ZERO_AMOUNT,
            SplitSupport.validate(100, Arrays.asList(100L, 0L)));
        assertEquals(SplitSupport.ValidationError.OVER_ALLOCATED,
            SplitSupport.validate(100, Arrays.asList(60L, 50L)));
        assertEquals(SplitSupport.ValidationError.UNDER_ALLOCATED,
            SplitSupport.validate(100, Arrays.asList(40L, 50L)));
        assertNull(SplitSupport.validate(100, Arrays.asList(40L, 60L)));
    }

    @Test
    public void negativeAutoRemainderIsOverAllocatedRatherThanZeroAmount() {
        assertEquals(SplitSupport.ValidationError.OVER_ALLOCATED,
            SplitSupport.validate(100, Arrays.asList(80L, 40L, -20L)));
        assertEquals(SplitSupport.ValidationError.ZERO_AMOUNT,
            SplitSupport.validate(100, Arrays.asList(100L, 0L)));
    }

    @Test
    public void budgetAlertsDependOnlyOnCategoryAndAmountChanges() {
        MoneyTransaction before = part("p", "one", 0, 40_000);
        MoneyTransaction after = part("p", "one", 0, 40_000);
        after.note = "Different note";
        after.advancedAmount = 40_000;
        after.debtParty = "An";
        assertFalse(SplitSupport.budgetChanged(before, after));
        after.amount++;
        assertTrue(SplitSupport.budgetChanged(before, after));
        after.amount = before.amount;
        after.category = "Khác";
        assertTrue(SplitSupport.budgetChanged(before, after));
        assertTrue(SplitSupport.budgetChanged(null, after));
    }

    @Test
    public void amountMismatchNeedsReviewAndFirstAdvanceReceivesRepayments() {
        MoneyTransaction parent = parent("p", 100_000);
        MoneyTransaction ordinary = part("p", "ordinary", 0, 40_000);
        MoneyTransaction firstAdvance = part("p", "first-advance", 1, 25_000);
        firstAdvance.advancedAmount = 25_000;
        MoneyTransaction secondAdvance = part("p", "second-advance", 2, 35_000);
        secondAdvance.advancedAmount = 35_000;
        List<MoneyTransaction> parts = Arrays.asList(ordinary, firstAdvance, secondAdvance);

        assertFalse(SplitSupport.needsReview(parent, parts));
        assertEquals("first-advance", SplitSupport.repaymentSplitTarget(parts, "p"));
        parent.amount = 90_000;
        assertTrue(SplitSupport.needsReview(parent, parts));
        ordinary.deleted = true;
        assertTrue(SplitSupport.needsReview(parent, parts));
        assertEquals("p", SplitSupport.repaymentSplitTarget(
            Arrays.asList(ordinary, transaction("plain", 10_000)), "p"));
    }

    @Test
    public void unsplitConsolidatesExpenseAdvancesAndFirstDebtParty() {
        MoneyTransaction parent = parent("p", 100_000);
        MoneyTransaction first = part("p", "one", 0, 40_000);
        first.advancedAmount = 15_000;
        first.debtParty = "An";
        MoneyTransaction second = part("p", "two", 1, 60_000);
        second.advancedAmount = 20_000;
        second.debtParty = "Bình";
        parent.reimbursementForSyncId = "stale";

        SplitSupport.consolidateRepaymentDetails(parent, Arrays.asList(first, second));
        assertEquals(35_000, parent.advancedAmount);
        assertEquals("An", parent.debtParty);
        assertEquals("", parent.reimbursementForSyncId);
    }

    @Test
    public void unsplitKeepsIncomeReimbursementOnlyWhenEveryPartAgrees() {
        MoneyTransaction parent = parent("p", 100_000);
        parent.type = TransactionType.INCOME;
        MoneyTransaction first = part("p", "one", 0, 40_000);
        first.type = TransactionType.INCOME;
        first.reimbursementForSyncId = "expense";
        MoneyTransaction second = part("p", "two", 1, 60_000);
        second.type = TransactionType.INCOME;
        second.reimbursementForSyncId = "expense";

        SplitSupport.consolidateRepaymentDetails(parent, Arrays.asList(first, second));
        assertEquals("expense", parent.reimbursementForSyncId);

        second.reimbursementForSyncId = "other";
        SplitSupport.consolidateRepaymentDetails(parent, Arrays.asList(first, second));
        assertEquals("", parent.reimbursementForSyncId);

        second.reimbursementForSyncId = "";
        SplitSupport.consolidateRepaymentDetails(parent, Arrays.asList(first, second));
        assertEquals("", parent.reimbursementForSyncId);
    }

    private static MoneyTransaction parent(String syncId, long total) {
        MoneyTransaction tx = transaction(syncId, total);
        tx.splitTotal = total;
        return tx;
    }

    private static MoneyTransaction part(String parent, String syncId, int position,
                                         long amount) {
        MoneyTransaction tx = transaction(syncId, amount);
        tx.parentSyncId = parent;
        tx.splitPosition = position;
        return tx;
    }

    private static MoneyTransaction transaction(String syncId, long amount) {
        MoneyTransaction tx = new MoneyTransaction();
        tx.syncId = syncId;
        tx.amount = amount;
        tx.type = TransactionType.EXPENSE;
        tx.category = "Mua sắm";
        tx.note = "note";
        return tx;
    }
}
