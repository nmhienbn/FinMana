package com.finmana.app.data;

/** Keeps the edit sheet's kind selection independent from Android UI classes. */
public final class TransactionKindMapper {
    private static final String UNCATEGORIZED = "Chưa phân loại";

    /** Editable financial fields collected from the sheet. */
    public static final class Fields {
        public String category = UNCATEGORIZED;
        public long advancedAmount;
        public String debtParty = "";
        public String reimbursementForSyncId = "";
        public String accountFrom = "";
        public String accountTo = "";
    }

    private TransactionKindMapper() {}

    /** Existing-row precedence is intentional: transfers and explicit loans win over legacy flags. */
    public static TransactionKind fromTransaction(MoneyTransaction transaction) {
        if (transaction == null) return TransactionKind.ORDINARY;
        if (transaction.internalTransfer) return TransactionKind.INTERNAL_TRANSFER;
        if (MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN.equals(transaction.debtKind)) {
            return TransactionKind.RECEIVABLE_LOAN;
        }
        if (transaction.isAdvance()) return TransactionKind.BILL_OR_ADVANCE;
        if (transaction.isRefund()) return TransactionKind.REFUND;
        if (transaction.isRepayment()) return TransactionKind.REPAYMENT;
        return TransactionKind.ORDINARY;
    }

    /** Applies one kind selection and clears fields which belong to every other kind. */
    public static void apply(TransactionKind kind, Fields fields, MoneyTransaction transaction) {
        if (transaction == null) throw new IllegalArgumentException("Transaction is required");
        TransactionKind selected = kind == null ? TransactionKind.ORDINARY : kind;
        Fields values = fields == null ? new Fields() : fields;
        long existingAdvancedAmount = transaction.advancedAmount;
        String existingDebtParty = transaction.debtParty;

        transaction.internalTransfer = selected == TransactionKind.INTERNAL_TRANSFER;
        transaction.reimbursementForSyncId = "";
        transaction.accountFrom = "";
        transaction.accountTo = "";
        transaction.advancedAmount = 0;
        transaction.debtParty = "";
        transaction.debtKind = MoneyTransaction.DEBT_KIND_NONE;
        transaction.category = cleanCategory(values.category);

        switch (selected) {
            case BILL_OR_ADVANCE:
                if (transaction.type == TransactionType.EXPENSE) {
                    // Bill people and amounts are edited only in ShareBillActivity.
                    transaction.advancedAmount = existingAdvancedAmount;
                    transaction.debtParty = existingDebtParty;
                }
                break;
            case RECEIVABLE_LOAN:
                if (transaction.type == TransactionType.EXPENSE) {
                    transaction.debtKind = MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN;
                    transaction.advancedAmount = capped(values.advancedAmount, transaction.amount);
                    transaction.debtParty = text(values.debtParty);
                    transaction.category = UNCATEGORIZED;
                }
                break;
            case REPAYMENT:
                transaction.reimbursementForSyncId = text(values.reimbursementForSyncId);
                break;
            case REFUND:
                if (transaction.type == TransactionType.INCOME) {
                    transaction.reimbursementForSyncId = text(values.reimbursementForSyncId);
                    transaction.debtKind = MoneyTransaction.DEBT_KIND_REFUND;
                }
                break;
            case INTERNAL_TRANSFER:
                transaction.accountFrom = text(values.accountFrom);
                transaction.accountTo = text(values.accountTo);
                break;
            case ORDINARY:
            default:
                break;
        }
    }

    private static long capped(long amount, long transactionAmount) {
        return Math.max(0, Math.min(amount, Math.max(0, transactionAmount)));
    }

    private static String cleanCategory(String value) {
        String category = text(value);
        return category.isEmpty() ? UNCATEGORIZED : category;
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }
}
