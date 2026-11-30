package com.finmana.app.google;

import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionType;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SplitSheetPlannerTest {
    @Test
    public void editsByPartIdAppendsNewAndRemovesMissingRows() {
        MoneyTransaction first = part("p", "one", 1, 40_000);
        MoneyTransaction moved = part("p", "two", 2, 30_000);
        MoneyTransaction added = part("p", "three", 3, 30_000);

        Map<String, List<SplitSheetPlanner.ExistingRow>> existing = new LinkedHashMap<>();
        existing.put("p", Arrays.asList(
            new SplitSheetPlanner.ExistingRow(7, SplitSheetPlanner.rowFor(moved)),
            row(3, first),
            row(9, part("p", "obsolete", 4, 1))));
        moved.note = "Edited remotely";
        Map<String, List<MoneyTransaction>> desired = new LinkedHashMap<>();
        desired.put("p", Arrays.asList(first, moved, added));

        SplitSheetPlanner.Plan plan = SplitSheetPlanner.plan(existing, desired, false);
        assertEquals(1, plan.updates.size());
        assertEquals(7, plan.updates.get(0).sheetRowNumber);
        assertEquals("Edited remotely", plan.updates.get(0).values.get(4));
        assertEquals(1, plan.appends.size());
        assertEquals("three", plan.appends.get(0).partSyncId);
        assertTrue(plan.deleteRows.isEmpty());
        assertFalse(plan.removals.get(0).deleteRow);
        assertEquals(Collections.nCopies(12, ""), plan.removals.get(0).values);
        assertEquals(4, plan.appends.get(0).values.get(7));
    }

    @Test
    public void unchangedNumericRepresentationsDoNotProduceWrites() {
        MoneyTransaction part = part("p", "one", 1, 40_000);
        part.advancedAmount = part.amount;
        part.debtParty = "An";
        List<Object> raw = new ArrayList<>(SplitSheetPlanner.rowFor(part));
        raw.set(0, Double.valueOf(((Long) raw.get(0)).doubleValue()));
        raw.set(2, "40000");
        raw.set(7, 2.0d);
        raw.set(8, "TRUE");
        Map<String, List<SplitSheetPlanner.ExistingRow>> existing = new LinkedHashMap<>();
        existing.put("p", Collections.singletonList(new SplitSheetPlanner.ExistingRow(2, raw)));
        Map<String, List<MoneyTransaction>> desired = new LinkedHashMap<>();
        desired.put("p", Collections.singletonList(part));

        assertTrue(SplitSheetPlanner.plan(existing, desired).isEmpty());
    }

    @Test
    public void formattedPartialAdvanceAndDebtKindDoNotProduceWrites() {
        MoneyTransaction part = part("p", "one", 1, 100_000);
        part.advancedAmount = 40_000;
        part.debtParty = "An";
        part.reimbursementForSyncId = "expense-1";
        part.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_LOAN;
        List<Object> raw = new ArrayList<>(SplitSheetPlanner.rowFor(part));
        assertEquals(12, raw.size());
        assertEquals(40_000L, raw.get(SplitSheetPlanner.COL_ADVANCE));
        raw.set(SplitSheetPlanner.COL_ADVANCE, "40.000 ₫");
        Map<String, List<SplitSheetPlanner.ExistingRow>> existing = new LinkedHashMap<>();
        existing.put("p", Collections.singletonList(new SplitSheetPlanner.ExistingRow(2, raw)));
        Map<String, List<MoneyTransaction>> desired = new LinkedHashMap<>();
        desired.put("p", Collections.singletonList(part));

        assertTrue(SplitSheetPlanner.plan(existing, desired).isEmpty());
    }

    @Test
    public void legacyFalseAdvanceAndMissingDebtKindDoNotProduceWrites() {
        MoneyTransaction part = part("p", "one", 1, 100_000);
        List<Object> raw = new ArrayList<>(SplitSheetPlanner.rowFor(part));
        raw.remove(SplitSheetPlanner.COL_DEBT_KIND);
        raw.set(SplitSheetPlanner.COL_ADVANCE, "FALSE");
        Map<String, List<SplitSheetPlanner.ExistingRow>> existing = new LinkedHashMap<>();
        existing.put("p", Collections.singletonList(new SplitSheetPlanner.ExistingRow(2, raw)));
        Map<String, List<MoneyTransaction>> desired = new LinkedHashMap<>();
        desired.put("p", Collections.singletonList(part));

        assertTrue(SplitSheetPlanner.plan(existing, desired).isEmpty());
    }

    @Test
    public void unSplitRemovesOnlyNamedParentAndTableDeletesRunDescending() {
        Map<String, List<SplitSheetPlanner.ExistingRow>> existing = new LinkedHashMap<>();
        existing.put("p", Arrays.asList(
            row(3, part("p", "one", 1, 40_000)),
            row(8, part("p", "two", 2, 60_000))));
        existing.put("untouched", Collections.singletonList(
            row(10, part("untouched", "other", 1, 50_000))));
        Map<String, List<MoneyTransaction>> desired = new LinkedHashMap<>();
        desired.put("p", Collections.emptyList());

        SplitSheetPlanner.Plan grid = SplitSheetPlanner.plan(existing, desired, false);
        assertEquals(2, grid.removals.size());
        assertTrue(grid.deleteRows.isEmpty());
        assertFalse(grid.removals.get(0).deleteRow);
        assertEquals(Collections.nCopies(12, ""), grid.removals.get(0).values);
        assertTrue(grid.appends.isEmpty());

        SplitSheetPlanner.Plan table = SplitSheetPlanner.plan(existing, desired, true);
        assertEquals(Arrays.asList(8, 3), table.deleteRows);
        assertTrue(table.removals.get(0).deleteRow);
        assertTrue(table.removals.get(0).values.isEmpty());
    }

    @Test
    public void rawRowsAreGroupedWithTheirActualSheetRowNumbers() {
        List<Object> ordinary = new ArrayList<>(Collections.nCopies(12, ""));
        List<Object> split = SplitSheetPlanner.rowFor(part("p", "one", 1, 40_000));
        Map<String, List<SplitSheetPlanner.ExistingRow>> grouped =
            SplitSheetPlanner.groupExistingRows(Arrays.asList(ordinary, split), 5);
        assertEquals(1, grouped.size());
        assertEquals(6, grouped.get("p").get(0).sheetRowNumber);
        assertEquals("one", grouped.get("p").get(0).partSyncId());
    }

    private static SplitSheetPlanner.ExistingRow row(int row, MoneyTransaction part) {
        return new SplitSheetPlanner.ExistingRow(row, SplitSheetPlanner.rowFor(part));
    }

    private static MoneyTransaction part(String parent, String syncId, int position,
                                         long amount) {
        MoneyTransaction tx = new MoneyTransaction();
        tx.syncId = syncId;
        tx.parentSyncId = parent;
        tx.splitPosition = position;
        tx.amount = amount;
        tx.occurredAt = 1_700_000_000_000L;
        tx.type = TransactionType.EXPENSE;
        tx.category = "Ăn uống";
        tx.note = "Note";
        return tx;
    }
}
