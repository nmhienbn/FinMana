package com.finmana.app.data.v2;

import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionType;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class FinanceCalculatorV2Test {
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final long JANUARY = at(2026, 1, 1);
    private static final long FEBRUARY = at(2026, 2, 1);
    private static final long MARCH = at(2026, 3, 1);

    @Test
    public void projectionBuildsSplitsBillsDebtsPaymentsAndLedger() {
        Fixture fixture = realisticFixture();
        ModelV2Snapshot snapshot = LegacyProjector.project(fixture.all, Collections.emptyList());

        assertEquals(11, snapshot.splits.size());
        assertEquals(2, snapshot.bills.size());
        BillEntity equal = bill(snapshot, "bl-equal-bill");
        assertEquals("equal-bill", equal.transactionSyncId);
        assertEquals("Bữa trưa chia đều", equal.title);
        assertEquals("EQUAL", equal.mode);
        assertEquals(100_000, equal.myShare);
        BillEntity custom = bill(snapshot, "bl-custom-bill");
        assertEquals("CUSTOM", custom.mode);
        assertEquals(120_000, custom.myShare);
        // The ordinary split has only a partial advance and is therefore not a share bill.
        assertFalse(snapshot.bills.stream().anyMatch(item -> "bl-generic-split".equals(item.syncId)));

        DebtEntity splitAdvance = debt(snapshot, "db-split-advance");
        assertEquals(DebtEntity.DIRECTION_THEY_OWE, splitAdvance.direction);
        assertEquals(DebtEntity.KIND_ADVANCE, splitAdvance.kind);
        assertEquals("generic-split", splitAdvance.originTransactionSyncId);
        assertEquals("sp-split-advance", splitAdvance.splitSyncId);
        assertEquals(40_000, splitAdvance.principal);

        DebtEntity billAdvance = debt(snapshot, "db-equal-an");
        assertEquals(DebtEntity.KIND_BILL, billAdvance.kind);
        assertEquals("bl-equal-bill", billAdvance.billSyncId);
        assertEquals("equal-bill", billAdvance.originTransactionSyncId);
        assertEquals("sp-equal-an", billAdvance.splitSyncId);

        DebtEntity paidForMe = debt(snapshot, "db-paid-for-me");
        assertEquals(DebtEntity.DIRECTION_I_OWE, paidForMe.direction);
        assertEquals(DebtEntity.KIND_PAID_FOR_ME, paidForMe.kind);
        assertNull(paidForMe.billSyncId);
        assertEquals("Hóa đơn", paidForMe.categoryName);
        assertEquals(DebtEntity.KIND_LOAN, debt(snapshot, "db-loan").kind);

        DebtPaymentEntity storedAllocation = payment(snapshot,
            "pm-overpay-linked-db-plain-advance");
        assertEquals(50_000, storedAllocation.amount);
        assertEquals("overpay-linked", storedAllocation.transactionSyncId);
        // The allocator's 30k excess is an ordinary split part, not a debt payment.
        assertFalse(snapshot.payments.stream().anyMatch(
            item -> item.syncId.startsWith("pm-overpay-excess-")));
        DebtPaymentEntity manualCash = payment(snapshot, "pm-pay-paid-for-me-db-paid-for-me");
        assertEquals(40_000, manualCash.amount);
        assertNull(manualCash.transactionSyncId);
        assertEquals("pay-loan", payment(snapshot, "pm-pay-loan-db-loan").transactionSyncId);

        assertEquals(7, countDirection(snapshot, DebtEntity.DIRECTION_THEY_OWE));
        assertEquals(2, countDirection(snapshot, DebtEntity.DIRECTION_I_OWE));
        assertFalse(snapshot.ledgerTransactionSyncIds.contains("split-food"));
        assertFalse(snapshot.ledgerTransactionSyncIds.contains("equal-an"));
        assertFalse(snapshot.ledgerTransactionSyncIds.contains("paid-for-me"));
        assertFalse(snapshot.ledgerTransactionSyncIds.contains("loan"));
        assertFalse(snapshot.ledgerTransactionSyncIds.contains("pay-paid-for-me"));
        assertFalse(snapshot.ledgerTransactionSyncIds.contains("deleted-expense"));
        assertTrue(snapshot.ledgerTransactionSyncIds.contains("overpayment"));
        assertTrue(personFor(snapshot, "Bảo Ngọc, Văn Minh").legacyGroup);
        assertFalse(syncIds(snapshot.debts).contains("db-deleted-expense"));
    }

    @Test
    public void incomeExpenseCategoriesAndRemainingDebtsMatchV9ForBothMonthsAndOverall() {
        Fixture fixture = realisticFixture();
        List<MoneyTransaction> active = active(fixture.all);
        ModelV2Snapshot snapshot = LegacyProjector.project(fixture.all, Collections.emptyList());
        FinanceCalculatorV2 actual = new FinanceCalculatorV2(ledger(fixture.all, snapshot), snapshot);

        assertPeriod(active, actual, JANUARY, FEBRUARY);
        assertPeriod(active, actual, FEBRUARY, MARCH);
        assertPeriod(active, actual, JANUARY, MARCH);

        assertEquals(receivable(active), actual.totalReceivableRemaining());
        assertEquals(payable(active), actual.totalPayableRemaining());
        // Both overpaid balances clamp to zero independently; no debt can subsidize another.
        assertEquals(0, actual.remaining("db-plain-advance"));
        assertEquals(0, actual.remaining("db-equal-an"));
        for (DebtEntity debt : snapshot.debts) {
            MoneyTransaction source = fixture.byId(debt.originTransactionSyncId);
            if (debt.splitSyncId != null) {
                source = fixture.byId(debt.splitSyncId.substring(3));
            }
            assertEquals(debt.syncId, FinanceCalculator.remainingDebt(source, active),
                actual.remaining(debt.syncId));
        }
    }

    @Test
    public void receivableLoanHasNoPersonalExpenseAndMatchesV9ThroughRepayment() {
        MoneyTransaction loan = tx("receivable-loan", TransactionType.EXPENSE, 400_000,
            at(2026, 1, 9), "Chưa phân loại");
        loan.advancedAmount = 400_000;
        loan.debtParty = "NGUYEN VAN A";
        loan.debtKind = MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN;
        MoneyTransaction repayment = tx("loan-repayment", TransactionType.INCOME, 150_000,
            at(2026, 1, 20), "Thu hộ");
        repayment.reimbursementForSyncId = loan.syncId;
        List<MoneyTransaction> all = new ArrayList<>(Arrays.asList(loan, repayment));

        ModelV2Snapshot snapshot = LegacyProjector.project(all, Collections.emptyList());
        DebtEntity debt = debt(snapshot, "db-receivable-loan");
        assertEquals(DebtEntity.DIRECTION_THEY_OWE, debt.direction);
        assertEquals(DebtEntity.KIND_LOAN, debt.kind);
        assertEquals(400_000, debt.principal);
        FinanceCalculatorV2 calculator = new FinanceCalculatorV2(all, snapshot);

        assertEquals(0, FinanceCalculator.expenseForReport(loan));
        assertEquals(0, calculator.expense(JANUARY, FEBRUARY));
        assertTrue(calculator.expenseByCategory(JANUARY, FEBRUARY).isEmpty());
        assertEquals(0, calculator.income(JANUARY, FEBRUARY));
        assertEquals(250_000, calculator.remaining(debt.syncId));
        assertEquals(250_000, FinanceCalculator.remainingDebt(loan, all));
        assertEquals(250_000, calculator.totalReceivableRemaining());
        assertTrue(ModelV2Check.compare(all, snapshot, VIETNAM).isEmpty());
    }

    @Test
    public void purchaseRefundsReduceOriginalMonthAndOnlyOverRefundIsIncome() {
        MoneyTransaction purchase = tx("refund-purchase", TransactionType.EXPENSE, 300_000,
            at(2026, 1, 9), "Mua sắm");
        purchase.refundedAmount = 300_000;
        MoneyTransaction first = tx("refund-first", TransactionType.INCOME, 200_000,
            at(2026, 2, 3), "Khác (thu)");
        first.debtKind = MoneyTransaction.DEBT_KIND_REFUND;
        first.reimbursementForSyncId = purchase.syncId;
        MoneyTransaction over = tx("refund-over", TransactionType.INCOME, 150_000,
            at(2026, 2, 4), "Khác (thu)");
        over.debtKind = MoneyTransaction.DEBT_KIND_REFUND;
        over.reimbursementForSyncId = purchase.syncId;
        List<MoneyTransaction> all = new ArrayList<>(Arrays.asList(purchase, first, over));

        ModelV2Snapshot snapshot = LegacyProjector.project(all, Collections.emptyList());
        FinanceCalculatorV2 calculator = new FinanceCalculatorV2(all, snapshot);
        assertEquals(0, calculator.expense(JANUARY, FEBRUARY));
        assertTrue(calculator.expenseByCategory(JANUARY, FEBRUARY).isEmpty());
        assertEquals(0, calculator.expense(FEBRUARY, MARCH));
        assertEquals(50_000, calculator.income(FEBRUARY, MARCH));
        assertTrue(snapshot.payments.isEmpty());
        assertTrue(ModelV2Check.compare(all, snapshot, VIETNAM).isEmpty());
    }

    @Test
    public void projectionIsDeterministicAndIndependentOfLegacyInputOrder() {
        Fixture fixture = realisticFixture();
        ModelV2Snapshot first = LegacyProjector.project(fixture.all, Collections.emptyList());
        ModelV2Snapshot second = LegacyProjector.project(fixture.all, Collections.emptyList());
        assertProjectionIdsEqual(first, second);

        List<MoneyTransaction> reversed = new ArrayList<>(fixture.all);
        Collections.reverse(reversed);
        ModelV2Snapshot reordered = LegacyProjector.project(reversed, Collections.emptyList());
        assertProjectionIdsEqual(first, reordered);
    }

    @Test
    public void existingPeopleKeepCustomIdsNamesAliasesAndUnreferencedRows() {
        Fixture fixture = realisticFixture();
        PersonEntity renamed = new PersonEntity();
        renamed.id = 42;
        renamed.syncId = "custom-person-id";
        renamed.displayName = "An (tên đã sửa)";
        renamed.normalizedKey = "nguyễn văn an";
        renamed.aliases = "NVA\nNGUYEN VAN AN";
        PersonEntity unreferenced = new PersonEntity();
        unreferenced.syncId = "keep-unreferenced";
        unreferenced.displayName = "Người lưu sẵn";
        unreferenced.normalizedKey = "người lưu sẵn";
        unreferenced.aliases = "old alias";

        ModelV2Snapshot first = LegacyProjector.project(fixture.all,
            Arrays.asList(renamed, unreferenced));
        PersonEntity retained = personBySyncId(first, "custom-person-id");
        assertEquals("An (tên đã sửa)", retained.displayName);
        assertEquals("NVA\nNGUYEN VAN AN", retained.aliases);
        assertEquals("custom-person-id", debt(first, "db-split-advance").personSyncId);
        assertTrue(syncIds(first.people).contains("keep-unreferenced"));
        // Person identity retains accents, unlike the legacy display/matching helper.
        assertFalse(syncIds(first.people).contains("pp-nguyen van an"));

        ModelV2Snapshot second = LegacyProjector.project(fixture.all, first.people);
        assertEquals(syncIds(first.people), syncIds(second.people));
        assertEquals("custom-person-id", debt(second, "db-equal-an").personSyncId);
        assertEquals("NVA\nNGUYEN VAN AN",
            personBySyncId(second, "custom-person-id").aliases);
    }

    @Test
    public void emptyProjectionProducesZeroesAndEmptyCategories() {
        ModelV2Snapshot snapshot = LegacyProjector.project(null, null);
        FinanceCalculatorV2 calculator = new FinanceCalculatorV2(null, snapshot);
        assertTrue(snapshot.people.isEmpty());
        assertTrue(snapshot.ledgerTransactionSyncIds.isEmpty());
        assertEquals(0, calculator.income(JANUARY, MARCH));
        assertEquals(0, calculator.expense(JANUARY, MARCH));
        assertTrue(calculator.expenseByCategory(JANUARY, MARCH).isEmpty());
        assertEquals(0, calculator.totalReceivableRemaining());
        assertEquals(0, calculator.totalPayableRemaining());
        assertEquals(0, calculator.remaining("missing"));
    }

    private static void assertPeriod(List<MoneyTransaction> active, FinanceCalculatorV2 actual,
                                     long from, long to) {
        List<MoneyTransaction> legacyPeriod = new ArrayList<>();
        for (MoneyTransaction transaction : active) {
            if (transaction.occurredAt >= from && transaction.occurredAt < to) {
                legacyPeriod.add(transaction);
            }
        }
        long expectedIncome = 0;
        long expectedExpense = 0;
        for (MoneyTransaction transaction : legacyPeriod) {
            if (transaction.type == TransactionType.INCOME) {
                expectedIncome += FinanceCalculator.incomeForReport(transaction, active);
            } else {
                expectedExpense += FinanceCalculator.expenseForReport(transaction);
            }
        }
        assertEquals("income " + from, expectedIncome, actual.income(from, to));
        assertEquals("expense " + from, expectedExpense, actual.expense(from, to));
        assertEquals("categories " + from,
            FinanceCalculator.expenseByCategory(legacyPeriod, false),
            actual.expenseByCategory(from, to));
    }

    private static Fixture realisticFixture() {
        Fixture f = new Fixture();
        f.add(tx("jan-salary", TransactionType.INCOME, 3_000_000, at(2026, 1, 1), "Lương"));
        f.add(tx("jan-food", TransactionType.EXPENSE, 120_000, at(2026, 1, 2), "Ăn uống"));
        MoneyTransaction transferOut = f.add(tx("transfer-out", TransactionType.EXPENSE,
            500_000, at(2026, 1, 3), "Chuyển khoản"));
        transferOut.internalTransfer = true;
        MoneyTransaction transferIn = f.add(tx("transfer-in", TransactionType.INCOME,
            500_000, at(2026, 1, 3), "Chuyển khoản"));
        transferIn.internalTransfer = true;

        f.parent("generic-split", 300_000, at(2026, 1, 5));
        f.part("generic-split", "split-food", 100_000, "Ăn uống", 0);
        MoneyTransaction splitAdvance = f.part("generic-split", "split-advance", 40_000,
            "Mua sắm", 1);
        splitAdvance.amount = 80_000;
        splitAdvance.advancedAmount = 40_000; // Deliberately partial: an ordinary advance, not a bill.
        splitAdvance.debtParty = "Nguyễn Văn An";
        f.part("generic-split", "split-travel", 120_000, "Đi lại", 2);

        f.parent("equal-bill", 300_000, at(2026, 1, 6)).note = "Bữa trưa chia đều";
        f.part("equal-bill", "equal-me", 100_000, "Ăn uống", 0);
        f.advancePart("equal-bill", "equal-an", 100_000, "Nguyễn Văn An", 1);
        f.advancePart("equal-bill", "equal-binh", 100_000, "Trần Bình", 2);

        f.parent("custom-bill", 400_000, at(2026, 1, 7)).note = "Bữa tối tùy chỉnh";
        f.part("custom-bill", "custom-me", 120_000, "Ăn uống", 0);
        f.advancePart("custom-bill", "custom-an", 100_000, "Nguyễn Văn An", 1);
        f.advancePart("custom-bill", "custom-binh", 180_000, "Trần Bình", 2);

        MoneyTransaction advance = f.add(tx("plain-advance", TransactionType.EXPENSE, 250_000,
            at(2026, 1, 8), "Chi hộ"));
        advance.advancedAmount = 50_000;
        advance.debtParty = "Bảo Ngọc, Văn Minh";

        MoneyTransaction paidForMe = f.add(tx("paid-for-me", TransactionType.EXPENSE, 120_000,
            at(2026, 1, 10), "Hóa đơn"));
        paidForMe.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_PAID_FOR_ME;
        paidForMe.debtParty = "Cô Lan";
        manual(paidForMe);
        MoneyTransaction loan = f.add(tx("loan", TransactionType.INCOME, 500_000,
            at(2026, 1, 11), "Khác (thu)"));
        loan.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_LOAN;
        loan.debtParty = "Chú Hải";
        manual(loan);

        MoneyTransaction deleted = f.add(tx("deleted-expense", TransactionType.EXPENSE, 900_000,
            at(2026, 1, 12), "Mua sắm"));
        deleted.deleted = true;

        f.repayment("pay-split-partial", TransactionType.INCOME, 10_000,
            at(2026, 1, 15), "split-advance");
        f.repayment("pay-equal-full", TransactionType.INCOME, 100_000,
            at(2026, 1, 16), "equal-an");
        MoneyTransaction cash = f.repayment("pay-paid-for-me", TransactionType.EXPENSE, 40_000,
            at(2026, 1, 18), "paid-for-me");
        manual(cash);
        MoneyTransaction deletedRepayment = f.repayment("deleted-repayment",
            TransactionType.INCOME, 999_000, at(2026, 1, 19), "split-advance");
        deletedRepayment.deleted = true;

        f.add(tx("feb-bonus", TransactionType.INCOME, 1_000_000, at(2026, 2, 1), "Thưởng"));
        f.add(tx("feb-travel", TransactionType.EXPENSE, 70_000, at(2026, 2, 2), "Đi lại"));
        f.repayment("pay-custom-an", TransactionType.INCOME, 40_000,
            at(2026, 2, 3), "custom-an");
        f.repayment("pay-custom-binh", TransactionType.INCOME, 180_000,
            at(2026, 2, 4), "custom-binh");

        // This is exactly how applyRepayment persists 50k allocated + 30k excess for an 80k row.
        f.parent("overpayment", 80_000, at(2026, 2, 5));
        MoneyTransaction allocated = f.part("overpayment", "overpay-linked", 50_000,
            "Thu hộ", 0);
        allocated.reimbursementForSyncId = "plain-advance";
        f.part("overpayment", "overpay-excess", 30_000, "Thu hộ", 1);

        f.repayment("pay-loan", TransactionType.EXPENSE, 100_000,
            at(2026, 2, 6), "loan");
        MoneyTransaction februaryAdvance = f.add(tx("feb-advance", TransactionType.EXPENSE,
            200_000, at(2026, 2, 8), "Mua sắm"));
        februaryAdvance.advancedAmount = 80_000;
        februaryAdvance.debtParty = "Lê Chi";
        return f;
    }

    private static long receivable(List<MoneyTransaction> all) {
        long total = 0;
        for (MoneyTransaction source : all) {
            if (source.isAdvance()) total += FinanceCalculator.remainingDebt(source, all);
        }
        return total;
    }

    private static long payable(List<MoneyTransaction> all) {
        long total = 0;
        for (MoneyTransaction source : all) {
            if (source.isPayable()) total += FinanceCalculator.remainingPayable(source, all);
        }
        return total;
    }

    private static List<MoneyTransaction> ledger(List<MoneyTransaction> all,
                                                  ModelV2Snapshot snapshot) {
        List<MoneyTransaction> result = new ArrayList<>();
        for (MoneyTransaction transaction : all) {
            if (!transaction.deleted
                    && snapshot.ledgerTransactionSyncIds.contains(transaction.syncId)) {
                result.add(transaction);
            }
        }
        return result;
    }

    private static List<MoneyTransaction> active(List<MoneyTransaction> all) {
        List<MoneyTransaction> result = new ArrayList<>();
        for (MoneyTransaction transaction : all) if (!transaction.deleted) result.add(transaction);
        return result;
    }

    private static void assertProjectionIdsEqual(ModelV2Snapshot first, ModelV2Snapshot second) {
        assertEquals(syncIds(first.people), syncIds(second.people));
        assertEquals(syncIds(first.splits), syncIds(second.splits));
        assertEquals(syncIds(first.bills), syncIds(second.bills));
        assertEquals(syncIds(first.debts), syncIds(second.debts));
        assertEquals(syncIds(first.payments), syncIds(second.payments));
        assertEquals(first.ledgerTransactionSyncIds, second.ledgerTransactionSyncIds);
    }

    private static int countDirection(ModelV2Snapshot snapshot, String direction) {
        int count = 0;
        for (DebtEntity debt : snapshot.debts) if (direction.equals(debt.direction)) count++;
        return count;
    }

    private static BillEntity bill(ModelV2Snapshot snapshot, String syncId) {
        for (BillEntity item : snapshot.bills) if (syncId.equals(item.syncId)) return item;
        throw new AssertionError("Missing bill " + syncId);
    }

    private static DebtEntity debt(ModelV2Snapshot snapshot, String syncId) {
        for (DebtEntity item : snapshot.debts) if (syncId.equals(item.syncId)) return item;
        throw new AssertionError("Missing debt " + syncId);
    }

    private static DebtPaymentEntity payment(ModelV2Snapshot snapshot, String syncId) {
        for (DebtPaymentEntity item : snapshot.payments) if (syncId.equals(item.syncId)) return item;
        throw new AssertionError("Missing payment " + syncId);
    }

    private static PersonEntity personFor(ModelV2Snapshot snapshot, String displayName) {
        for (PersonEntity item : snapshot.people) if (displayName.equals(item.displayName)) return item;
        throw new AssertionError("Missing person " + displayName);
    }

    private static PersonEntity personBySyncId(ModelV2Snapshot snapshot, String syncId) {
        for (PersonEntity item : snapshot.people) if (syncId.equals(item.syncId)) return item;
        throw new AssertionError("Missing person " + syncId);
    }

    private static <T> List<String> syncIds(List<T> entities) {
        List<String> result = new ArrayList<>();
        for (T entity : entities) {
            if (entity instanceof PersonEntity) result.add(((PersonEntity) entity).syncId);
            else if (entity instanceof TransactionSplitEntity) {
                result.add(((TransactionSplitEntity) entity).syncId);
            } else if (entity instanceof BillEntity) result.add(((BillEntity) entity).syncId);
            else if (entity instanceof DebtEntity) result.add(((DebtEntity) entity).syncId);
            else if (entity instanceof DebtPaymentEntity) {
                result.add(((DebtPaymentEntity) entity).syncId);
            }
        }
        return result;
    }

    private static MoneyTransaction tx(String syncId, TransactionType type, long amount,
                                       long occurredAt, String category) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.syncId = syncId;
        transaction.type = type;
        transaction.amount = amount;
        transaction.occurredAt = occurredAt;
        transaction.category = category;
        transaction.note = syncId;
        transaction.sourcePackage = "bank";
        transaction.sourceName = "Bank";
        transaction.parser = "bank";
        return transaction;
    }

    private static void manual(MoneyTransaction transaction) {
        transaction.sourcePackage = "manual";
        transaction.sourceName = "Thủ công";
        transaction.parser = "manual";
        if (transaction.isRepayment()) transaction.category = "Trả nợ";
    }

    private static long at(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(VIETNAM).toInstant().toEpochMilli();
    }

    private static final class Fixture {
        final List<MoneyTransaction> all = new ArrayList<>();

        MoneyTransaction add(MoneyTransaction transaction) {
            all.add(transaction);
            return transaction;
        }

        MoneyTransaction byId(String syncId) {
            for (MoneyTransaction transaction : all) {
                if (syncId.equals(transaction.syncId)) return transaction;
            }
            throw new AssertionError("Missing fixture " + syncId);
        }

        MoneyTransaction parent(String syncId, long amount, long occurredAt) {
            MoneyTransaction parent = add(tx(syncId, TransactionType.EXPENSE, amount,
                occurredAt, MoneyTransaction.SPLIT_CATEGORY));
            parent.splitTotal = amount;
            if ("overpayment".equals(syncId)) parent.type = TransactionType.INCOME;
            return parent;
        }

        MoneyTransaction part(String parentId, String syncId, long amount,
                              String category, int position) {
            MoneyTransaction parent = byId(parentId);
            MoneyTransaction part = add(tx(syncId, parent.type, amount,
                parent.occurredAt, category));
            part.parentSyncId = parentId;
            part.splitPosition = position;
            part.sourceName = parent.sourceName;
            part.sourcePackage = parent.sourcePackage;
            part.parser = "split";
            return part;
        }

        MoneyTransaction advancePart(String parentId, String syncId, long amount,
                                     String party, int position) {
            MoneyTransaction part = part(parentId, syncId, amount, "Ăn uống", position);
            part.advancedAmount = amount;
            part.debtParty = party;
            return part;
        }

        MoneyTransaction repayment(String syncId, TransactionType type, long amount,
                                   long occurredAt, String targetId) {
            MoneyTransaction repayment = add(tx(syncId, type, amount, occurredAt,
                "Thu hộ"));
            repayment.reimbursementForSyncId = targetId;
            return repayment;
        }
    }
}
