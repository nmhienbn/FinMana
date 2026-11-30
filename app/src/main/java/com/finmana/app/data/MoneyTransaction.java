package com.finmana.app.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
    tableName = "transactions",
    indices = {
        @Index(value = "fingerprint", unique = true),
        @Index(value = "syncId", unique = true),
        @Index(value = "parentSyncId")
    }
)
public class MoneyTransaction implements java.io.Serializable {
    private static final long serialVersionUID = 1L;
    public static final String SPLIT_CATEGORY = "Nhiều danh mục";

    @PrimaryKey(autoGenerate = true)
    public long id;
    @NonNull
    public String syncId;
    public long amount;
    public TransactionType type;
    public long occurredAt;
    @NonNull
    public String sourcePackage;
    @NonNull
    public String sourceName;
    @NonNull
    public String rawNotification;
    @NonNull
    public String note;
    @NonNull
    public String category;
    @NonNull
    public String parser;
    @NonNull
    public String fingerprint;
    public boolean synced;
    public boolean deleted;
    @Nullable
    public Long deletedAt;
    /** Portion of an expense paid on behalf of other people. */
    public long advancedAmount;
    @NonNull
    public String debtParty;
    /** syncId of the original expense when this income is a reimbursement. */
    @NonNull
    public String reimbursementForSyncId;
    /** Transfer between accounts owned by the user; excluded from income/expense. */
    public boolean internalTransfer;
    @NonNull
    public String accountFrom;
    @NonNull
    public String accountTo;
    /** Non-empty on a child row that belongs to the transaction with this syncId. */
    @NonNull
    public String parentSyncId;
    /** Total allocated to children; zero means this top-level row is not split. */
    public long splitTotal;
    public int splitPosition;
    /** Incremented by every local edit so a stale push cannot mark new content synced. */
    public long localRevision;

    public MoneyTransaction() {
        this.syncId = java.util.UUID.randomUUID().toString();
        this.sourcePackage = "";
        this.sourceName = "";
        this.rawNotification = "";
        this.note = "";
        this.category = "Chưa phân loại";
        this.parser = "";
        this.fingerprint = "";
        this.synced = false;
        this.deleted = false;
        this.deletedAt = null;
        this.advancedAmount = 0;
        this.debtParty = "";
        this.reimbursementForSyncId = "";
        this.internalTransfer = false;
        this.accountFrom = "";
        this.accountTo = "";
        this.parentSyncId = "";
        this.splitTotal = 0;
        this.splitPosition = 0;
        this.localRevision = 0;
    }

    public boolean isAdvance() {
        return type == TransactionType.EXPENSE && advancedAmount > 0;
    }

    public boolean isReimbursement() {
        return type == TransactionType.INCOME && !reimbursementForSyncId.isEmpty();
    }

    public boolean isSplitPart() {
        return !parentSyncId.isEmpty();
    }

    public boolean isSplitParent() {
        return !isSplitPart() && splitTotal > 0;
    }

    public long unallocatedAmount() {
        return Math.max(0, amount - splitTotal);
    }

    public long personalExpenseAmount() {
        return type == TransactionType.EXPENSE && !internalTransfer
            ? Math.max(0, amount - advancedAmount - splitTotal) : 0;
    }
}
