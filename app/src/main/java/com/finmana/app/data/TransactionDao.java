package com.finmana.app.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import java.util.Collections;
import java.util.List;

@Dao
public interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY occurredAt DESC")
    LiveData<List<MoneyTransaction>> observeActive();

    @Query("SELECT * FROM transactions WHERE deleted = 1 AND parentSyncId = '' ORDER BY deletedAt DESC")
    LiveData<List<MoneyTransaction>> observeDeleted();

    @Query("SELECT * FROM transactions WHERE deleted = 1 AND parentSyncId != '' " +
        "ORDER BY parentSyncId, splitPosition")
    LiveData<List<MoneyTransaction>> observeDeletedParts();

    @Query("SELECT * FROM transactions WHERE synced = 0 AND parentSyncId = '' ORDER BY occurredAt ASC")
    List<MoneyTransaction> unsynced();

    @Query("SELECT * FROM transactions WHERE syncId = :syncId LIMIT 1")
    MoneyTransaction getBySyncId(String syncId);

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    MoneyTransaction getById(long id);

    @Query("SELECT category FROM transactions " +
        "WHERE type = :type AND deleted = 0 AND TRIM(category) != '' " +
        "AND category != 'Nhiều danh mục' GROUP BY category " +
        "ORDER BY COUNT(*) DESC, category ASC LIMIT :limit")
    List<String> getMostUsedCategories(String type, int limit);

    @Query("SELECT * FROM transactions WHERE sourcePackage = :sourcePackage " +
        "AND type = :type AND deleted = 0 AND parentSyncId = '' " +
        "ORDER BY occurredAt DESC LIMIT 100")
    List<MoneyTransaction> getRecentBySourceAndType(String sourcePackage, String type);

    @Query("SELECT COUNT(*) FROM transactions p WHERE p.deleted = 0 AND p.parentSyncId = '' " +
        "AND p.occurredAt >= :from AND p.occurredAt < :to " +
        "AND ((p.splitTotal = 0 AND TRIM(p.note) = '') OR " +
        "(p.splitTotal > 0 AND EXISTS (SELECT 1 FROM transactions c " +
        "WHERE c.parentSyncId = p.syncId AND TRIM(c.note) = '')))")
    int countMissingNotes(long from, long to);

    @Query("SELECT COUNT(*) FROM transactions p WHERE p.deleted = 0 AND p.parentSyncId = '' " +
        "AND p.internalTransfer = 0 AND p.occurredAt >= :from AND p.occurredAt < :to " +
        "AND COALESCE(p.reimbursementForSyncId, '') = '' " +
        "AND NOT (p.splitTotal = 0 AND p.advancedAmount > 0 AND p.advancedAmount >= p.amount) " +
        "AND ((p.splitTotal = 0 AND (TRIM(COALESCE(p.category, '')) = '' " +
        "OR LOWER(TRIM(p.category)) = LOWER('Chưa phân loại'))) OR " +
        "(p.splitTotal > 0 AND EXISTS (SELECT 1 FROM transactions c " +
        "WHERE c.parentSyncId = p.syncId AND c.deleted = 0 " +
        "AND (TRIM(COALESCE(c.category, '')) = '' " +
        "OR LOWER(TRIM(c.category)) = LOWER('Chưa phân loại')))))")
    int countUncategorized(long from, long to);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insert(MoneyTransaction transaction);

    @Update
    void update(MoneyTransaction transaction);

    @Query("UPDATE transactions SET note = :note, category = :category, synced = 0, " +
        "localRevision = localRevision + 1 WHERE id = :id")
    void updateQuickNote(long id, String note, String category);

    @Query("UPDATE transactions SET note = :note, synced = 0, " +
        "localRevision = localRevision + 1 WHERE id = :id")
    void updateNote(long id, String note);

    @Query("UPDATE transactions SET category = :category, synced = 0, " +
        "localRevision = localRevision + 1 WHERE id = :id")
    void updateCategory(long id, String category);

    @Query("UPDATE transactions SET category = :newName, synced = 0, " +
        "localRevision = localRevision + 1 WHERE category = :originalName")
    void renameCategoryRows(String originalName, String newName);

    @Query("UPDATE transactions SET synced = 0, localRevision = localRevision + 1 " +
        "WHERE parentSyncId = '' AND EXISTS (SELECT 1 FROM transactions c " +
        "WHERE c.parentSyncId = transactions.syncId AND c.category = :originalName)")
    void markSplitParentsForCategoryRename(String originalName);

    @Transaction
    default void renameCategory(String originalName, String newName) {
        markSplitParentsForCategoryRename(originalName);
        renameCategoryRows(originalName, newName);
    }

    @Delete
    void delete(MoneyTransaction transaction);

    @Query("UPDATE transactions SET deleted = 1, deletedAt = :timestamp, synced = 0, " +
        "localRevision = localRevision + 1 WHERE id = :id")
    void softDelete(long id, long timestamp);

    @Query("UPDATE transactions SET deleted = 0, deletedAt = NULL, synced = 0, " +
        "localRevision = localRevision + 1 WHERE id = :id")
    void restore(long id);

    @Query("DELETE FROM transactions WHERE deleted = 1 AND deletedAt < :olderThan")
    void purgeOldDeleted(long olderThan);

    @Query("SELECT * FROM transactions WHERE deleted = 1 AND parentSyncId = '' ORDER BY deletedAt DESC")
    List<MoneyTransaction> getDeletedList();

    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY occurredAt DESC")
    List<MoneyTransaction> getActiveList();

    @Query("SELECT * FROM transactions WHERE occurredAt >= :from AND occurredAt < :to AND deleted = 0")
    List<MoneyTransaction> getByTimeRange(long from, long to);

    @Query("UPDATE transactions SET synced = 0 WHERE synced = 1")
    void resetAllSynced();

    /** Returns zero when a local edit happened after this push snapshot was read. */
    @Query("UPDATE transactions SET synced = 1 WHERE id = :id AND localRevision = :localRevision")
    int markSynced(long id, long localRevision);

    @Query("SELECT * FROM transactions WHERE parentSyncId = :parentSyncId AND deleted = 0 " +
        "ORDER BY splitPosition ASC, id ASC")
    List<MoneyTransaction> getParts(String parentSyncId);

    @Query("SELECT * FROM transactions WHERE parentSyncId = :parentSyncId AND deleted = 0 " +
        "ORDER BY splitPosition ASC, id ASC")
    LiveData<List<MoneyTransaction>> observeParts(String parentSyncId);

    @Query("DELETE FROM transactions WHERE parentSyncId = :parentSyncId")
    void deleteParts(String parentSyncId);

    @Query("UPDATE transactions SET deleted = 1, deletedAt = :timestamp, synced = :synced, " +
        "localRevision = localRevision + 1 WHERE parentSyncId = :parentSyncId")
    void softDeleteParts(String parentSyncId, long timestamp, boolean synced);

    @Query("UPDATE transactions SET deleted = 0, deletedAt = NULL, synced = :synced, " +
        "localRevision = localRevision + 1 WHERE parentSyncId = :parentSyncId")
    void restoreParts(String parentSyncId, boolean synced);

    /** Used only after a complete remote merge, not for a local edit. */
    @Query("UPDATE transactions SET synced = :synced WHERE parentSyncId = :parentSyncId")
    void setPartsSynced(String parentSyncId, boolean synced);

    /** Conditional counterpart to markSynced for the parent's captured revision. */
    @Query("UPDATE transactions SET synced = 1 WHERE parentSyncId = :parentSyncId AND EXISTS " +
        "(SELECT 1 FROM transactions p WHERE p.syncId = :parentSyncId " +
        "AND p.localRevision = :parentLocalRevision)")
    int markPartsSynced(String parentSyncId, long parentLocalRevision);

    @Query("UPDATE transactions SET synced = 0, localRevision = localRevision + 1 " +
        "WHERE parentSyncId = :parentSyncId")
    void markPartsEdited(String parentSyncId);

    @Query("UPDATE transactions SET splitTotal = COALESCE((SELECT SUM(amount) FROM transactions " +
        "WHERE parentSyncId = :parentSyncId AND deleted = 0), 0) WHERE syncId = :parentSyncId")
    void recomputeSplitTotal(String parentSyncId);

    @Query("UPDATE transactions SET parentSyncId = :newSyncId WHERE parentSyncId = :oldSyncId")
    void rekeyParts(String oldSyncId, String newSyncId);

    @Query("UPDATE transactions SET reimbursementForSyncId = :newSyncId, synced = 0, " +
        "localRevision = localRevision + 1 WHERE reimbursementForSyncId IN (:oldSyncIds) " +
        "AND reimbursementForSyncId != :newSyncId")
    void repointReimbursements(List<String> oldSyncIds, String newSyncId);

    @Query("DELETE FROM transactions WHERE parentSyncId != '' AND NOT EXISTS " +
        "(SELECT 1 FROM transactions p WHERE p.syncId = transactions.parentSyncId)")
    void purgeOrphanParts();

    @Transaction
    default void replaceSplit(MoneyTransaction parent, List<MoneyTransaction> parts) {
        deleteParts(parent.syncId);
        long total = 0;
        for (MoneyTransaction part : parts) {
            part.id = 0;
            part.localRevision++;
            part.synced = false;
            if (insert(part) != -1) total += part.amount;
        }
        parent.splitTotal = total;
        parent.localRevision++;
        update(parent);
    }

    @Transaction
    default void saveSplitWithRepayments(MoneyTransaction parent, List<MoneyTransaction> parts,
                                         List<String> oldRepaymentTargets,
                                         String repaymentTargetSyncId) {
        replaceSplit(parent, parts);
        if (oldRepaymentTargets != null && !oldRepaymentTargets.isEmpty()
                && repaymentTargetSyncId != null && !repaymentTargetSyncId.isEmpty()) {
            repointReimbursements(oldRepaymentTargets, repaymentTargetSyncId);
        }
    }

    @Transaction
    default void rekeyOrdinary(MoneyTransaction transaction, String newSyncId) {
        String oldSyncId = transaction.syncId;
        transaction.syncId = newSyncId;
        update(transaction);
        repointReimbursements(Collections.singletonList(oldSyncId), newSyncId);
    }

    @Transaction
    default void rekeySplitParent(MoneyTransaction parent, String newSyncId,
                                  boolean queueForPush) {
        String oldSyncId = parent.syncId;
        parent.syncId = newSyncId;
        if (queueForPush) {
            parent.synced = false;
            parent.localRevision++;
        }
        update(parent);
        rekeyParts(oldSyncId, newSyncId);
        if (queueForPush) markPartsEdited(newSyncId);
        repointReimbursements(Collections.singletonList(oldSyncId), newSyncId);
    }

    @Transaction
    default void markSplitForPush(MoneyTransaction parent) {
        parent.synced = false;
        parent.localRevision++;
        update(parent);
        markPartsEdited(parent.syncId);
    }

    @Transaction
    default void unsplit(MoneyTransaction parent, String category) {
        unsplit(parent, category, Collections.<String>emptyList(), true);
    }

    @Transaction
    default void unsplit(MoneyTransaction parent, String category,
                         List<String> partSyncIds, boolean localEdit) {
        deleteParts(parent.syncId);
        if (partSyncIds != null && !partSyncIds.isEmpty()) {
            repointReimbursements(partSyncIds, parent.syncId);
        }
        parent.splitTotal = 0;
        parent.category = category;
        if (localEdit) {
            parent.synced = false;
            parent.localRevision++;
        }
        update(parent);
    }

    @Transaction
    default void deleteWithParts(MoneyTransaction parent) {
        deleteParts(parent.syncId);
        delete(parent);
    }

    @Transaction
    default void softDeleteWithParts(MoneyTransaction parent, long timestamp) {
        softDeleteParts(parent.syncId, timestamp, false);
        softDelete(parent.id, timestamp);
        parent.deleted = true;
        parent.deletedAt = timestamp;
        parent.synced = false;
        parent.localRevision++;
    }

    @Transaction
    default void restoreWithParts(MoneyTransaction parent) {
        restoreParts(parent.syncId, false);
        restore(parent.id);
        parent.deleted = false;
        parent.deletedAt = null;
        parent.synced = false;
        parent.localRevision++;
    }

    /** Every category name used by any transaction (including split parts and trashed rows). */
    @Query("SELECT DISTINCT category FROM transactions WHERE category != ''")
    List<String> distinctCategories();
}
