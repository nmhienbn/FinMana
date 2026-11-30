package com.finmana.app.google;

import com.finmana.app.data.MoneyTransaction;

import java.util.Objects;

/** Merge action for a remote split parent which already has a local counterpart. */
public enum SplitMergeDecision {
    LOCAL_WINS,
    APPLY_REMOTE,
    MARK_UNSYNCED,
    UNSPLIT_LOCAL,
    NO_CHANGE,
    SKIP;

    /** Backward-compatible form: an absent month row conservatively keeps the split for re-push. */
    public static SplitMergeDecision decide(MoneyTransaction local,
                                            MoneyTransaction remote,
                                            int tabRowCount) {
        boolean remoteStillSplit = remote == null
            || MoneyTransaction.SPLIT_CATEGORY.equals(remote.category);
        return decide(local, remote, tabRowCount, remoteStillSplit);
    }

    /**
     * Local unsynced edits always win. With no tab rows, the month row decides
     * whether this is a real remote unsplit or a missing tab which needs re-push.
     */
    public static SplitMergeDecision decide(MoneyTransaction local,
                                            MoneyTransaction remote,
                                            int tabRowCount,
                                            boolean remoteRowStillSplit) {
        if (local == null) return SKIP;
        if (!local.synced) return LOCAL_WINS;
        if (tabRowCount <= 0) {
            if (!local.isSplitParent()) return NO_CHANGE;
            return remoteRowStillSplit ? MARK_UNSYNCED : UNSPLIT_LOCAL;
        }
        if (remote == null) return SKIP;
        return remoteDiffers(local, remote) ? APPLY_REMOTE : NO_CHANGE;
    }

    /** Backward-compatible primitive form for callers without a month-row input. */
    public static SplitMergeDecision decide(boolean localPresent, boolean localSynced,
                                            boolean localSplitParent, int tabRowCount,
                                            boolean remoteDiffers) {
        return decide(localPresent, localSynced, localSplitParent, tabRowCount,
            true, remoteDiffers);
    }

    /** Primitive form including the month row's split marker (category or purpose). */
    public static SplitMergeDecision decide(boolean localPresent, boolean localSynced,
                                            boolean localSplitParent, int tabRowCount,
                                            boolean remoteRowStillSplit,
                                            boolean remoteDiffers) {
        if (!localPresent) return SKIP;
        if (!localSynced) return LOCAL_WINS;
        if (tabRowCount <= 0) {
            if (!localSplitParent) return NO_CHANGE;
            return remoteRowStillSplit ? MARK_UNSYNCED : UNSPLIT_LOCAL;
        }
        return remoteDiffers ? APPLY_REMOTE : NO_CHANGE;
    }

    /** Compares domain content, deliberately excluding local id, revision and sync state. */
    public static boolean remoteDiffers(MoneyTransaction local, MoneyTransaction remote) {
        if (local == remote) return false;
        if (local == null || remote == null) return true;
        return local.amount != remote.amount
            || local.type != remote.type
            || local.occurredAt != remote.occurredAt
            || !Objects.equals(local.syncId, remote.syncId)
            || !Objects.equals(local.sourcePackage, remote.sourcePackage)
            || !Objects.equals(local.sourceName, remote.sourceName)
            || !Objects.equals(local.rawNotification, remote.rawNotification)
            || !Objects.equals(local.note, remote.note)
            || !Objects.equals(local.category, remote.category)
            || !Objects.equals(local.parser, remote.parser)
            || !Objects.equals(local.fingerprint, remote.fingerprint)
            || local.deleted != remote.deleted
            || !Objects.equals(local.deletedAt, remote.deletedAt)
            || local.advancedAmount != remote.advancedAmount
            || !Objects.equals(local.debtParty, remote.debtParty)
            || !Objects.equals(local.reimbursementForSyncId, remote.reimbursementForSyncId)
            || local.internalTransfer != remote.internalTransfer
            || !Objects.equals(local.accountFrom, remote.accountFrom)
            || !Objects.equals(local.accountTo, remote.accountTo)
            || !Objects.equals(local.parentSyncId, remote.parentSyncId)
            || local.splitTotal != remote.splitTotal
            || local.splitPosition != remote.splitPosition;
    }
}
