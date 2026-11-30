package com.finmana.app.google;

import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionType;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SplitMergeDecisionTest {
    @Test
    public void localUnsyncedEditAlwaysWins() {
        MoneyTransaction local = splitParent();
        local.synced = false;
        MoneyTransaction remote = splitParent();
        remote.note = "Remote";
        assertEquals(SplitMergeDecision.LOCAL_WINS,
            SplitMergeDecision.decide(local, remote, 2));
        assertEquals(SplitMergeDecision.LOCAL_WINS,
            SplitMergeDecision.decide(local, remote, 0));
    }

    @Test
    public void syncedSplitWithoutRowsIsQueuedForPushButOrdinaryIsNot() {
        MoneyTransaction split = splitParent();
        split.synced = true;
        assertEquals(SplitMergeDecision.MARK_UNSYNCED,
            SplitMergeDecision.decide(split, null, 0));

        MoneyTransaction ordinary = splitParent();
        ordinary.splitTotal = 0;
        ordinary.synced = true;
        assertEquals(SplitMergeDecision.NO_CHANGE,
            SplitMergeDecision.decide(ordinary, null, 0));
    }

    @Test
    public void syncedSplitWithoutRowsUsesTheMonthRowSplitMarker() {
        MoneyTransaction split = splitParent();
        split.synced = true;
        assertEquals(SplitMergeDecision.UNSPLIT_LOCAL,
            SplitMergeDecision.decide(split, null, 0, false));
        assertEquals(SplitMergeDecision.MARK_UNSYNCED,
            SplitMergeDecision.decide(split, null, 0, true));

        split.synced = false;
        assertEquals(SplitMergeDecision.LOCAL_WINS,
            SplitMergeDecision.decide(split, null, 0, false));
    }

    @Test
    public void primitiveDecisionSupportsRemoteUnsplitWithoutAffectingOrdinaryRows() {
        assertEquals(SplitMergeDecision.UNSPLIT_LOCAL,
            SplitMergeDecision.decide(true, true, true, 0, false, false));
        assertEquals(SplitMergeDecision.MARK_UNSYNCED,
            SplitMergeDecision.decide(true, true, true, 0, true, false));
        assertEquals(SplitMergeDecision.NO_CHANGE,
            SplitMergeDecision.decide(true, true, false, 0, false, false));
    }

    @Test
    public void remoteContentIsAppliedOnlyWhenItDiffers() {
        MoneyTransaction local = splitParent();
        local.synced = true;
        MoneyTransaction remote = splitParent();
        assertEquals(SplitMergeDecision.NO_CHANGE,
            SplitMergeDecision.decide(local, remote, 2));

        remote.note = "Remote edit";
        assertEquals(SplitMergeDecision.APPLY_REMOTE,
            SplitMergeDecision.decide(local, remote, 2));
        remote.note = local.note;
        remote.synced = !local.synced;
        assertEquals(SplitMergeDecision.NO_CHANGE,
            SplitMergeDecision.decide(local, remote, 2));
    }

    @Test
    public void primitiveDecisionHasTheSamePrecedenceAndSkipsAbsentLocal() {
        assertEquals(SplitMergeDecision.SKIP,
            SplitMergeDecision.decide(false, false, true, 0, true));
        assertEquals(SplitMergeDecision.LOCAL_WINS,
            SplitMergeDecision.decide(true, false, true, 0, true));
        assertEquals(SplitMergeDecision.MARK_UNSYNCED,
            SplitMergeDecision.decide(true, true, true, 0, true));
        assertEquals(SplitMergeDecision.APPLY_REMOTE,
            SplitMergeDecision.decide(true, true, true, 1, true));
    }

    private static MoneyTransaction splitParent() {
        MoneyTransaction tx = new MoneyTransaction();
        tx.syncId = "parent";
        tx.type = TransactionType.EXPENSE;
        tx.amount = 100_000;
        tx.splitTotal = 100_000;
        tx.note = "Local";
        tx.category = MoneyTransaction.SPLIT_CATEGORY;
        return tx;
    }
}
