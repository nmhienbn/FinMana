package com.finmana.app.data;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TransactionKindMapperTest {
    @Test
    public void existingRowsUseTransferLoanAdvanceThenRepaymentPrecedence() {
        MoneyTransaction transaction = transaction(TransactionType.EXPENSE, 500_000);
        transaction.internalTransfer = true;
        transaction.debtKind = MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN;
        transaction.advancedAmount = 500_000;
        transaction.reimbursementForSyncId = "old-debt";
        assertEquals(TransactionKind.INTERNAL_TRANSFER,
            TransactionKindMapper.fromTransaction(transaction));

        transaction.internalTransfer = false;
        assertEquals(TransactionKind.RECEIVABLE_LOAN,
            TransactionKindMapper.fromTransaction(transaction));

        transaction.debtKind = MoneyTransaction.DEBT_KIND_NONE;
        assertEquals(TransactionKind.BILL_OR_ADVANCE,
            TransactionKindMapper.fromTransaction(transaction));

        transaction.advancedAmount = 0;
        assertEquals(TransactionKind.REPAYMENT,
            TransactionKindMapper.fromTransaction(transaction));

        transaction.reimbursementForSyncId = "";
        assertEquals(TransactionKind.ORDINARY,
            TransactionKindMapper.fromTransaction(transaction));
    }

    @Test
    public void receivableLoanUsesFullPrincipalAndClearsUnrelatedFields() {
        MoneyTransaction transaction = transaction(TransactionType.EXPENSE, 400_000);
        transaction.internalTransfer = true;
        transaction.reimbursementForSyncId = "old-debt";
        transaction.accountFrom = "Old account";
        transaction.accountTo = "New account";
        TransactionKindMapper.Fields fields = new TransactionKindMapper.Fields();
        fields.category = "Mua sắm";
        fields.advancedAmount = 400_000;
        fields.debtParty = " NGUYEN VAN A ";

        TransactionKindMapper.apply(TransactionKind.RECEIVABLE_LOAN, fields, transaction);

        assertEquals(MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN, transaction.debtKind);
        assertEquals(400_000, transaction.advancedAmount);
        assertEquals("NGUYEN VAN A", transaction.debtParty);
        assertEquals("Chưa phân loại", transaction.category);
        assertEquals("", transaction.reimbursementForSyncId);
        assertFalse(transaction.internalTransfer);
        assertFalse(transaction.isPayable());
        assertEquals(0, transaction.personalExpenseAmount());
    }

    @Test
    public void billAndAdvanceKeepExistingDebtAndIgnoreRemovedInlineInputs() {
        MoneyTransaction transaction = transaction(TransactionType.EXPENSE, 250_000);
        transaction.advancedAmount = 200_000;
        transaction.debtParty = "Bảo Ngọc";
        TransactionKindMapper.Fields fields = new TransactionKindMapper.Fields();
        fields.category = "Ăn uống";
        fields.advancedAmount = 300_000;
        fields.debtParty = "NGUYEN VAN A";

        TransactionKindMapper.apply(TransactionKind.BILL_OR_ADVANCE, fields, transaction);

        assertEquals(MoneyTransaction.DEBT_KIND_NONE, transaction.debtKind);
        assertEquals(200_000, transaction.advancedAmount);
        assertEquals("Bảo Ngọc", transaction.debtParty);
        assertEquals("Ăn uống", transaction.category);
        assertTrue(transaction.isAdvance());
    }

    @Test
    public void billWithoutAnExistingAdvanceRemainsAnOrdinaryExpense() {
        MoneyTransaction transaction = transaction(TransactionType.EXPENSE, 250_000);
        TransactionKindMapper.Fields fields = new TransactionKindMapper.Fields();
        fields.category = "Ăn uống";
        fields.advancedAmount = 100_000;
        fields.debtParty = "Bảo Ngọc";

        TransactionKindMapper.apply(TransactionKind.BILL_OR_ADVANCE, fields, transaction);

        assertEquals(0, transaction.advancedAmount);
        assertEquals("", transaction.debtParty);
        assertFalse(transaction.isAdvance());
        assertEquals("Ăn uống", transaction.category);
    }

    @Test
    public void switchingFromSharedBillToOrdinaryExpenseClearsTheAdvance() {
        MoneyTransaction transaction = transaction(TransactionType.EXPENSE, 250_000);
        transaction.advancedAmount = 200_000;
        transaction.debtParty = "Bảo Ngọc";
        TransactionKindMapper.Fields fields = new TransactionKindMapper.Fields();
        fields.category = "Ăn uống";

        TransactionKindMapper.apply(TransactionKind.ORDINARY, fields, transaction);

        assertEquals(0, transaction.advancedAmount);
        assertEquals("", transaction.debtParty);
        assertFalse(transaction.isAdvance());
        assertEquals("Ăn uống", transaction.category);
    }

    @Test
    public void repaymentKeepsOnlyLinkAndOrdinaryClearsAllLegacyBusinessFields() {
        MoneyTransaction transaction = transaction(TransactionType.INCOME, 150_000);
        transaction.debtKind = MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN;
        transaction.advancedAmount = 100_000;
        transaction.debtParty = "NGUYEN VAN A";
        transaction.internalTransfer = true;
        transaction.accountFrom = "Old account";
        transaction.accountTo = "New account";
        TransactionKindMapper.Fields fields = new TransactionKindMapper.Fields();
        fields.category = "Thu hộ";
        fields.reimbursementForSyncId = " loan-1 ";

        TransactionKindMapper.apply(TransactionKind.REPAYMENT, fields, transaction);
        assertEquals("loan-1", transaction.reimbursementForSyncId);
        assertEquals(MoneyTransaction.DEBT_KIND_NONE, transaction.debtKind);
        assertFalse(transaction.internalTransfer);

        TransactionKindMapper.apply(TransactionKind.ORDINARY, fields, transaction);
        assertEquals("", transaction.reimbursementForSyncId);
        assertEquals(0, transaction.advancedAmount);
        assertEquals("", transaction.debtParty);
        assertEquals(MoneyTransaction.DEBT_KIND_NONE, transaction.debtKind);
        assertEquals("", transaction.accountFrom);
        assertEquals("", transaction.accountTo);
    }

    @Test
    public void refundRoundTripKeepsPurchaseLinkAndSwitchingKindUnlinksIt() {
        MoneyTransaction transaction = transaction(TransactionType.INCOME, 150_000);
        transaction.debtKind = MoneyTransaction.DEBT_KIND_REFUND;
        transaction.reimbursementForSyncId = "purchase-1";
        assertEquals(TransactionKind.REFUND, TransactionKindMapper.fromTransaction(transaction));
        assertFalse(transaction.isRepayment());

        TransactionKindMapper.Fields fields = new TransactionKindMapper.Fields();
        fields.category = "Mua sắm";
        fields.reimbursementForSyncId = " purchase-2 ";
        TransactionKindMapper.apply(TransactionKind.REFUND, fields, transaction);
        assertEquals(TransactionKind.REFUND, TransactionKindMapper.fromTransaction(transaction));
        assertEquals("purchase-2", transaction.reimbursementForSyncId);
        assertEquals(MoneyTransaction.DEBT_KIND_REFUND, transaction.debtKind);
        assertFalse(transaction.isRepayment());

        TransactionKindMapper.apply(TransactionKind.ORDINARY, fields, transaction);
        assertEquals("", transaction.reimbursementForSyncId);
        assertEquals(MoneyTransaction.DEBT_KIND_NONE, transaction.debtKind);
    }

    @Test
    public void refundSelectionOnExpenseBehavesAsOrdinary() {
        MoneyTransaction transaction = transaction(TransactionType.EXPENSE, 150_000);
        TransactionKindMapper.Fields fields = new TransactionKindMapper.Fields();
        fields.reimbursementForSyncId = "purchase-1";
        TransactionKindMapper.apply(TransactionKind.REFUND, fields, transaction);
        assertEquals(TransactionKind.ORDINARY, TransactionKindMapper.fromTransaction(transaction));
        assertEquals("", transaction.reimbursementForSyncId);
        assertEquals(MoneyTransaction.DEBT_KIND_NONE, transaction.debtKind);
    }

    @Test
    public void internalTransferKeepsOnlyAccountsAndSelectedCategory() {
        MoneyTransaction transaction = transaction(TransactionType.EXPENSE, 800_000);
        TransactionKindMapper.Fields fields = new TransactionKindMapper.Fields();
        fields.category = "Chuyển khoản";
        fields.accountFrom = " Cash ";
        fields.accountTo = " Bank ";
        TransactionKindMapper.apply(TransactionKind.INTERNAL_TRANSFER, fields, transaction);

        assertTrue(transaction.internalTransfer);
        assertEquals("Cash", transaction.accountFrom);
        assertEquals("Bank", transaction.accountTo);
        assertEquals("Chuyển khoản", transaction.category);
        assertEquals(MoneyTransaction.DEBT_KIND_NONE, transaction.debtKind);
        assertEquals(0, transaction.personalExpenseAmount());
    }

    private static MoneyTransaction transaction(TransactionType type, long amount) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.syncId = "tx-1";
        transaction.type = type;
        transaction.amount = amount;
        return transaction;
    }
}
