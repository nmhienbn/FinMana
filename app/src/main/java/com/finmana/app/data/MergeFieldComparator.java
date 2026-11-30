package com.finmana.app.data;

import com.finmana.app.google.GoogleSheetsSync;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Compares only fields which are actually persisted by the Sheet merge operations. */
public final class MergeFieldComparator {
    private MergeFieldComparator() {}

    public static boolean sameMonthStoredFields(MoneyTransaction local,
                                                GoogleSheetsSync.SheetRow remote,
                                                boolean splitParent) {
        return local != null && remote != null && firstDifference(local, remote, splitParent) == null;
    }

    /**
     * Name of the first stored field that differs between the local row and the Sheet row,
     * or null when they are identical. Used to explain "Cập nhật N gd" in the sync report.
     */
    public static String firstDifference(MoneyTransaction local,
                                         GoogleSheetsSync.SheetRow remote,
                                         boolean splitParent) {
        if (local == null || remote == null) return "missing";
        if (local.amount != remote.amount) return "amount";
        if (local.type != remote.type) return "type";
        if (splitParent) return null;
        if (sheetTimeDiffers(local.occurredAt, remote.occurredAt)) return "occurredAt";
        if (!Objects.equals(local.syncId, remote.syncId)) return "syncId";
        if (!Objects.equals(local.category, remote.category)) return "category";
        if (!Objects.equals(local.note, remote.note)) return "note";
        if (!Objects.equals(local.sourceName, remote.sourceName)) return "sourceName";
        if (!Objects.equals(local.parser, remote.parser)) return "parser";
        if (!Objects.equals(local.sourcePackage, remote.sourcePackage)) return "sourcePackage";
        if (!Objects.equals(local.rawNotification, remote.rawNotification)) return "rawNotification";
        if (local.advancedAmount != remote.advancedAmount) return "advancedAmount";
        if (!Objects.equals(local.debtParty, remote.debtParty)) return "debtParty";
        if (!Objects.equals(local.reimbursementForSyncId, remote.reimbursementForSyncId)) {
            return "reimbursementForSyncId";
        }
        if (!Objects.equals(local.debtKind, remote.debtKind)) return "debtKind";
        if (local.internalTransfer != remote.internalTransfer) return "internalTransfer";
        if (!Objects.equals(local.accountFrom, remote.accountFrom)) return "accountFrom";
        if (!Objects.equals(local.accountTo, remote.accountTo)) return "accountTo";
        return null;
    }

    private static final java.util.TimeZone VN = java.util.TimeZone.getTimeZone("Asia/Ho_Chi_Minh");

    /**
     * True when the Sheet carries a different time that should replace the local one.
     * A Sheet time of exactly 00:00:00 on the same day is treated as "date only" (the time was
     * lost when the cell was edited by hand), so the precise local time is kept.
     */
    public static boolean sheetTimeDiffers(long localMillis, long sheetMillis) {
        if (Math.abs(localMillis - sheetMillis) < 1000) return false;
        return !isDateOnlyOnSameDay(localMillis, sheetMillis);
    }

    /** Sheet value is midnight (Vietnam time) on the same calendar day as the local time. */
    public static boolean isDateOnlyOnSameDay(long localMillis, long sheetMillis) {
        java.util.Calendar sheet = java.util.Calendar.getInstance(VN);
        sheet.setTimeInMillis(sheetMillis);
        boolean midnight = sheet.get(java.util.Calendar.HOUR_OF_DAY) == 0
            && sheet.get(java.util.Calendar.MINUTE) == 0
            && sheet.get(java.util.Calendar.SECOND) == 0;
        if (!midnight) return false;
        java.util.Calendar local = java.util.Calendar.getInstance(VN);
        local.setTimeInMillis(localMillis);
        return local.get(java.util.Calendar.YEAR) == sheet.get(java.util.Calendar.YEAR)
            && local.get(java.util.Calendar.DAY_OF_YEAR) == sheet.get(java.util.Calendar.DAY_OF_YEAR);
    }

    public static boolean sameSplitParts(List<MoneyTransaction> local,
                                         List<MoneyTransaction> remote) {
        if (local == null || remote == null || local.size() != remote.size()) return false;
        Map<String, MoneyTransaction> localById = new HashMap<>();
        for (MoneyTransaction part : local) localById.put(part.syncId, part);
        for (MoneyTransaction part : remote) {
            MoneyTransaction old = localById.get(part.syncId);
            if (old == null || !sameSplitPartStoredFields(old, part)) return false;
        }
        return true;
    }

    public static boolean sameSplitPartStoredFields(MoneyTransaction local,
                                                    MoneyTransaction remote) {
        if (local == null || remote == null) return false;
        return Objects.equals(local.syncId, remote.syncId)
            && local.amount == remote.amount
            && local.splitPosition == remote.splitPosition
            && Objects.equals(local.category, remote.category)
            && Objects.equals(local.note, remote.note)
            && local.advancedAmount == remote.advancedAmount
            && Objects.equals(local.debtParty, remote.debtParty)
            && Objects.equals(local.reimbursementForSyncId, remote.reimbursementForSyncId)
            && Objects.equals(local.debtKind, remote.debtKind);
    }
}
