package com.finmana.app.data;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;

public class FinanceCalculatorTest {
    @Test
    public void splitBillAndTwoReimbursements_reportPersonalCostAndCloseDebt() {
        MoneyTransaction bill = transaction(TransactionType.EXPENSE, 300_000);
        bill.syncId = "bill-1";
        bill.advancedAmount = 200_000;
        bill.debtParty = "An, Bình";

        MoneyTransaction fromAn = transaction(TransactionType.INCOME, 100_000);
        fromAn.reimbursementForSyncId = bill.syncId;
        MoneyTransaction fromBinh = transaction(TransactionType.INCOME, 100_000);
        fromBinh.reimbursementForSyncId = bill.syncId;

        assertEquals(100_000, FinanceCalculator.expenseForReport(bill));
        assertEquals(0, FinanceCalculator.incomeForReport(fromAn));
        assertEquals(0, FinanceCalculator.remainingDebt(
            bill, Arrays.asList(bill, fromAn, fromBinh)));
    }

    @Test
    public void partialReimbursement_keepsOutstandingDebt() {
        MoneyTransaction bill = transaction(TransactionType.EXPENSE, 300_000);
        bill.syncId = "bill-2";
        bill.advancedAmount = 200_000;
        MoneyTransaction repayment = transaction(TransactionType.INCOME, 100_000);
        repayment.reimbursementForSyncId = bill.syncId;

        assertEquals(100_000, FinanceCalculator.remainingDebt(
            bill, Arrays.asList(bill, repayment)));
    }

    @Test
    public void internalTransfer_isExcludedFromIncomeAndExpense() {
        MoneyTransaction outgoing = transaction(TransactionType.EXPENSE, 2_000_000);
        outgoing.internalTransfer = true;
        outgoing.accountFrom = "Tài khoản chi tiêu";
        outgoing.accountTo = "Tài khoản tích lũy";
        MoneyTransaction incoming = transaction(TransactionType.INCOME, 2_000_000);
        incoming.internalTransfer = true;

        assertEquals(0, FinanceCalculator.expenseForReport(outgoing));
        assertEquals(0, FinanceCalculator.incomeForReport(incoming));
    }

    @Test
    public void fullySplitExpense_countsOnlyPartsByTheirCategories() {
        MoneyTransaction parent = transaction(TransactionType.EXPENSE, 450_000);
        parent.syncId = "parent";
        parent.category = MoneyTransaction.SPLIT_CATEGORY;
        parent.splitTotal = 450_000;
        MoneyTransaction food = part(parent, "food", 200_000, "Ăn uống");
        MoneyTransaction shopping = part(parent, "shopping", 150_000, "Mua sắm");
        MoneyTransaction travel = part(parent, "travel", 100_000, "Đi lại");
        java.util.List<MoneyTransaction> all = Arrays.asList(parent, food, shopping, travel);

        assertEquals(0, parent.personalExpenseAmount());
        long parts = food.personalExpenseAmount() + shopping.personalExpenseAmount()
            + travel.personalExpenseAmount();
        assertEquals(450_000, parts);
        java.util.Map<String, Long> totals = FinanceCalculator.expenseByCategory(all, false);
        assertEquals(Long.valueOf(200_000), totals.get("Ăn uống"));
        assertEquals(Long.valueOf(150_000), totals.get("Mua sắm"));
        assertEquals(Long.valueOf(100_000), totals.get("Đi lại"));
        assertEquals(false, totals.containsKey(MoneyTransaction.SPLIT_CATEGORY));
    }

    @Test
    public void partiallyAllocatedParent_contributesRemainderUnderSplitCategory() {
        MoneyTransaction parent = transaction(TransactionType.EXPENSE, 450_000);
        parent.syncId = "partial";
        parent.category = MoneyTransaction.SPLIT_CATEGORY;
        parent.splitTotal = 300_000;
        MoneyTransaction food = part(parent, "food-partial", 200_000, "Ăn uống");
        MoneyTransaction shopping = part(parent, "shopping-partial", 100_000, "Mua sắm");
        java.util.Map<String, Long> totals = FinanceCalculator.expenseByCategory(
            Arrays.asList(parent, food, shopping), false);

        assertEquals(Long.valueOf(150_000), totals.get(MoneyTransaction.SPLIT_CATEGORY));
        assertEquals(150_000, FinanceCalculator.expenseForReport(parent));
    }

    @Test
    public void advancedPart_tracksDebtAndRepaymentWithoutPersonalExpense() {
        MoneyTransaction parent = transaction(TransactionType.EXPENSE, 200_000);
        parent.syncId = "advance-parent";
        parent.splitTotal = 200_000;
        parent.category = MoneyTransaction.SPLIT_CATEGORY;
        MoneyTransaction advance = part(parent, "advance-part", 200_000, "Chi hộ");
        advance.advancedAmount = advance.amount;
        advance.debtParty = "An";
        MoneyTransaction repayment = transaction(TransactionType.INCOME, 200_000);
        repayment.reimbursementForSyncId = advance.syncId;

        assertEquals(0, advance.personalExpenseAmount());
        assertEquals(200_000, FinanceCalculator.remainingDebt(advance,
            Arrays.asList(parent, advance)));
        assertEquals(0, FinanceCalculator.remainingDebt(advance,
            Arrays.asList(parent, advance, repayment)));
        assertEquals(0, FinanceCalculator.expenseByCategory(
            Arrays.asList(parent, advance, repayment), true).size());
    }

    @Test
    public void splitIncome_twoReimbursementsAndNormalPart_countsOnlyNormalPart() {
        MoneyTransaction parent = transaction(TransactionType.INCOME, 450_000);
        parent.syncId = "income-parent";
        parent.category = MoneyTransaction.SPLIT_CATEGORY;
        parent.splitTotal = 450_000;
        MoneyTransaction first = part(parent, "income-1", 200_000, "Thu hộ");
        first.reimbursementForSyncId = "debt-1";
        MoneyTransaction second = part(parent, "income-2", 150_000, "Thu hộ");
        second.reimbursementForSyncId = "debt-2";
        MoneyTransaction normal = part(parent, "income-3", 100_000, "Bán hàng");

        long income = 0;
        for (MoneyTransaction tx : Arrays.asList(parent, first, second, normal)) {
            income += FinanceCalculator.incomeForReport(tx);
        }
        assertEquals(100_000, income);
        assertEquals(0, FinanceCalculator.incomeForReport(parent));
    }

    @Test
    public void paidForMePayable_countsOriginalExpenseButNotOutgoingRepayment() {
        MoneyTransaction payable = transaction(TransactionType.EXPENSE, 120_000);
        payable.syncId = "payable-paid-for-me";
        payable.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_PAID_FOR_ME;
        MoneyTransaction repayment = transaction(TransactionType.EXPENSE, 50_000);
        repayment.reimbursementForSyncId = payable.syncId;

        assertEquals(120_000, FinanceCalculator.expenseForReport(payable));
        assertEquals(0, FinanceCalculator.expenseForReport(repayment));
        assertEquals(70_000, FinanceCalculator.remainingPayable(payable,
            Arrays.asList(payable, repayment)));
    }

    @Test
    public void loanAndOutgoingRepayment_areExcludedFromIncomeAndExpense() {
        MoneyTransaction loan = transaction(TransactionType.INCOME, 500_000);
        loan.syncId = "payable-loan";
        loan.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_LOAN;
        MoneyTransaction repayment = transaction(TransactionType.EXPENSE, 100_000);
        repayment.reimbursementForSyncId = loan.syncId;

        assertEquals(0, FinanceCalculator.incomeForReport(loan));
        assertEquals(0, FinanceCalculator.expenseForReport(repayment));
        assertEquals(400_000, FinanceCalculator.remainingPayable(loan,
            Arrays.asList(loan, repayment)));
    }

    @Test
    public void incomeByCategory_usesReportablePartsAndRespectsProxySetting() {
        MoneyTransaction parent = transaction(TransactionType.INCOME, 450_000);
        parent.syncId = "income-category-parent";
        parent.category = MoneyTransaction.SPLIT_CATEGORY;
        parent.splitTotal = 450_000;
        MoneyTransaction sales = part(parent, "sales-part", 300_000, "Bán hàng");
        MoneyTransaction proxy = part(parent, "proxy-part", 150_000, "Thu hộ");
        MoneyTransaction reimbursement = transaction(TransactionType.INCOME, 100_000);
        reimbursement.category = "Khác (thu)";
        reimbursement.reimbursementForSyncId = "debt-category";
        java.util.List<MoneyTransaction> all = Arrays.asList(parent, sales, proxy, reimbursement);

        java.util.Map<String, Long> visible = FinanceCalculator.incomeByCategory(all, false);
        assertEquals(Long.valueOf(300_000), visible.get("Bán hàng"));
        assertEquals(Long.valueOf(150_000), visible.get("Thu hộ"));
        assertEquals(false, visible.containsKey("Khác (thu)"));
        assertEquals(1, FinanceCalculator.incomeByCategory(all, true).size());
    }

    private MoneyTransaction part(MoneyTransaction parent, String syncId, long amount,
                                  String category) {
        MoneyTransaction part = transaction(parent.type, amount);
        part.parentSyncId = parent.syncId;
        part.syncId = syncId;
        part.category = category;
        return part;
    }

    private MoneyTransaction transaction(TransactionType type, long amount) {
        MoneyTransaction result = new MoneyTransaction();
        result.type = type;
        result.amount = amount;
        return result;
    }
}
