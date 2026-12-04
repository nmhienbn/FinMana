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
    public static final String DEBT_KIND_NONE = "";
    /** Someone else paid this manual expense on the user's behalf. */
    public static final String DEBT_KIND_PAYABLE_PAID_FOR_ME = "PAYABLE_PAID_FOR_ME";
    /** A manually recorded cash loan received by the user; not reportable income. */
    public static final String DEBT_KIND_PAYABLE_LOAN = "PAYABLE_LOAN";
    /** Money lent to someone else; its principal is a receivable, not personal expense. */
    public static final String DEBT_KIND_RECEIVABLE_LOAN = "RECEIVABLE_LOAN";
    /** A purchase refund linked through reimbursementForSyncId, never a debt repayment. */
    public static final String DEBT_KIND_REFUND = "refund";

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
    /** Receivable portion of an expense: an advance, shared-bill share, or loan principal. */
    public long advancedAmount;
    @NonNull
    public String debtParty;
    /** syncId of the source debt for a repayment, or source purchase for a refund. */
    @NonNull
    public String reimbursementForSyncId;
    /** Empty for ordinary rows; identifies explicit payable or receivable debt semantics. */
    @NonNull
    public String debtKind;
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
    /** Derived total of active purchase refunds, capped at refundableAmount(). Not synced. */
    public long refundedAmount;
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
        this.debtKind = DEBT_KIND_NONE;
        this.internalTransfer = false;
        this.accountFrom = "";
        this.accountTo = "";
        this.parentSyncId = "";
        this.splitTotal = 0;
        this.refundedAmount = 0;
        this.splitPosition = 0;
        this.localRevision = 0;
    }

    public boolean isAdvance() {
        return type == TransactionType.EXPENSE && advancedAmount > 0;
    }

    public boolean isReimbursement() {
        return type == TransactionType.INCOME && !reimbursementForSyncId.isEmpty();
    }

    public boolean isRefund() {
        return RefundSupport.isRefund(this);
    }

    public boolean isRepayment() {
        return !isRefund() && !reimbursementForSyncId.isEmpty()
            && (type == TransactionType.INCOME || type == TransactionType.EXPENSE);
    }

    public boolean isPayable() {
        return DEBT_KIND_PAYABLE_PAID_FOR_ME.equals(debtKind)
            || DEBT_KIND_PAYABLE_LOAN.equals(debtKind);
    }

    public long debtPrincipalAmount() {
        return isPayable() ? amount : advancedAmount;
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

    /** Expense before derived refunds, also used to cap linked refunds. */
    public long refundableAmount() {
        // Loan principals and repayments never become personal income/expense.
        return type == TransactionType.EXPENSE && !internalTransfer && !isRepayment()
            && !DEBT_KIND_PAYABLE_LOAN.equals(debtKind)
            ? Math.max(0, amount - advancedAmount - splitTotal) : 0;
    }

    public long personalExpenseAmount() {
        // An outgoing repayment settles a payable which was counted when it was recorded.
        return Math.max(0, refundableAmount() - refundedAmount);
    }
}
