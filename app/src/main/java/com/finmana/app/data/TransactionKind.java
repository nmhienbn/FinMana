package com.finmana.app.data;

/** User-facing interpretation of a legacy transaction's financial fields. */
public enum TransactionKind {
    ORDINARY,
    BILL_OR_ADVANCE,
    RECEIVABLE_LOAN,
    REPAYMENT,
    REFUND,
    INTERNAL_TRANSFER
}
