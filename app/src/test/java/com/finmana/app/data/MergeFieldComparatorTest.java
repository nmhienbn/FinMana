package com.finmana.app.data;

import com.finmana.app.google.GoogleSheetsSync;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

public class MergeFieldComparatorTest {
    @Test
    public void monthComparisonIgnoresUnstoredMetadataButDetectsMergedChanges() {
        MoneyTransaction local = monthTransaction();
        GoogleSheetsSync.SheetRow same = monthRow("tx-1", 50_000, "Note", 10_000);
        assertTrue(MergeFieldComparator.sameMonthStoredFields(local, same, false));

        assertFalse(MergeFieldComparator.sameMonthStoredFields(local,
            monthRow("tx-1", 50_000, "Edited", 10_000), false));
        assertFalse(MergeFieldComparator.sameMonthStoredFields(local,
            monthRow("tx-1", 51_000, "Note", 10_000), false));
        assertFalse(MergeFieldComparator.sameMonthStoredFields(local,
            monthRow("other", 50_000, "Note", 10_000), false));
    }

    @Test
    public void timeChangesOnTheSheetAreDetectedButSubSecondDriftIsNot() {
        MoneyTransaction local = monthTransaction();
        local.occurredAt += 400; // Sheet times only keep whole seconds
        assertEquals(null, MergeFieldComparator.firstDifference(local,
            monthRow("tx-1", 50_000, "Note", 10_000), false));
        local.occurredAt += 3_600_000L;
        assertEquals("occurredAt", MergeFieldComparator.firstDifference(local,
            monthRow("tx-1", 50_000, "Note", 10_000), false));
        // Split parents keep their own time (parts copy it), so time is not compared.
        local.category = MoneyTransaction.SPLIT_CATEGORY;
        local.splitTotal = local.amount;
        assertEquals(null, MergeFieldComparator.firstDifference(local,
            monthRow("tx-1", 50_000, "Note", 10_000), true));
    }

    @Test
    public void midnightOnTheSameDayIsTreatedAsDateOnly() {
        // 2026-08-06 08:29:21 and 2026-08-06 00:00:00 in Asia/Ho_Chi_Minh (UTC+7)
        long precise = 1_785_979_761_000L;
        long sheetMidnight = 1_785_949_200_000L;
        assertFalse(MergeFieldComparator.sheetTimeDiffers(precise, sheetMidnight));
        assertTrue(MergeFieldComparator.isDateOnlyOnSameDay(precise, sheetMidnight));
        // Midnight of another day, or a real non-midnight time, is a real change.
        assertTrue(MergeFieldComparator.sheetTimeDiffers(precise, sheetMidnight - 86_400_000L));
        assertTrue(MergeFieldComparator.sheetTimeDiffers(precise, sheetMidnight + 3_600_000L));
    }

    @Test
    public void splitMonthComparisonOnlyUsesParentFieldsAppliedByMerge() {
        MoneyTransaction local = monthTransaction();
        local.category = MoneyTransaction.SPLIT_CATEGORY;
        local.splitTotal = local.amount;
        GoogleSheetsSync.SheetRow same = monthRow("other-sheet-id", 50_000, "Remote note", 0);
        assertTrue(MergeFieldComparator.sameMonthStoredFields(local, same, true));
        assertFalse(MergeFieldComparator.sameMonthStoredFields(local,
            monthRow("other-sheet-id", 49_000, "Remote note", 0), true));
    }

    @Test
    public void splitPartComparisonIgnoresLocalMetadataAndDetectsStoredChanges() {
        MoneyTransaction local = splitPart();
        local.id = 42;
        local.synced = false;
        local.localRevision = 8;
        MoneyTransaction same = splitPart();
        same.id = 999;
        same.occurredAt = 123_456;
        same.type = null;
        assertTrue(MergeFieldComparator.sameSplitParts(
            Collections.singletonList(local), Collections.singletonList(same)));

        same.note = "Remote edit";
        assertFalse(MergeFieldComparator.sameSplitParts(
            Collections.singletonList(local), Collections.singletonList(same)));
        same.note = local.note;
        same.advancedAmount = local.amount;
        assertFalse(MergeFieldComparator.sameSplitPartStoredFields(local, same));
    }

    @Test
    public void debtKindDifferencesAreDetectedForMonthRowsAndSplitParts() {
        MoneyTransaction month = monthTransaction();
        assertEquals("debtKind", MergeFieldComparator.firstDifference(month,
            monthRow("tx-1", 50_000, "Note", 10_000, MoneyTransaction.DEBT_KIND_NONE), false));

        MoneyTransaction local = splitPart();
        MoneyTransaction remote = splitPart();
        remote.debtKind = MoneyTransaction.DEBT_KIND_NONE;
        assertFalse(MergeFieldComparator.sameSplitPartStoredFields(local, remote));
    }

    @Test
    public void syncResultCountsEachUpdatedSyncIdOnce() {
        TransactionRepository.SyncResult result = new TransactionRepository.SyncResult();
        result.markUpdated("parent");
        result.markUpdated("parent");
        result.markUpdated("other");
        result.markUpdated(null);

        assertEquals(2, result.updated);
        assertTrue(result.summary().contains("Cập nhật 2 gd"));
    }

    private static MoneyTransaction monthTransaction() {
        MoneyTransaction tx = new MoneyTransaction();
        tx.syncId = "tx-1";
        tx.amount = 50_000;
        tx.type = TransactionType.EXPENSE;
        tx.occurredAt = 1_700_000_000_000L;
        tx.category = "Ăn uống";
        tx.note = "Note";
        tx.sourceName = "Bank";
        tx.parser = "parser";
        tx.sourcePackage = "package";
        tx.rawNotification = "Raw";
        tx.advancedAmount = 10_000;
        tx.debtParty = "An";
        tx.reimbursementForSyncId = "expense-1";
        tx.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_LOAN;
        tx.internalTransfer = true;
        tx.accountFrom = "A";
        tx.accountTo = "B";
        return tx;
    }

    private static GoogleSheetsSync.SheetRow monthRow(String syncId, long amount,
                                                        String note, long advancedAmount) {
        return monthRow(syncId, amount, note, advancedAmount,
            MoneyTransaction.DEBT_KIND_PAYABLE_LOAN);
    }

    private static GoogleSheetsSync.SheetRow monthRow(String syncId, long amount,
                                                        String note, long advancedAmount,
                                                        String debtKind) {
        return new GoogleSheetsSync.SheetRow(syncId, 1_700_000_000_000L,
            TransactionType.EXPENSE, amount, "Ăn uống", note, "Bank", "parser",
            "package", "Raw", advancedAmount, "An", "expense-1", true, "A", "B",
            debtKind, false);
    }

    private static MoneyTransaction splitPart() {
        MoneyTransaction part = new MoneyTransaction();
        part.syncId = "part-1";
        part.parentSyncId = "parent";
        part.amount = 20_000;
        part.type = TransactionType.EXPENSE;
        part.category = "Ăn uống";
        part.note = "Part note";
        part.splitPosition = 2;
        part.advancedAmount = 5_000;
        part.debtParty = "An";
        part.reimbursementForSyncId = "expense-1";
        part.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_PAID_FOR_ME;
        return part;
    }
}
