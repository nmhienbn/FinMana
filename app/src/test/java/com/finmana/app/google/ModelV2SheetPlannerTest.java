package com.finmana.app.google;

import com.finmana.app.data.v2.BillEntity;
import com.finmana.app.data.v2.DebtEntity;
import com.finmana.app.data.v2.DebtPaymentEntity;
import com.finmana.app.data.v2.FinanceCalculatorV2;
import com.finmana.app.data.v2.ModelV2Snapshot;
import com.finmana.app.data.v2.PersonEntity;

import org.junit.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ModelV2SheetPlannerTest {
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    @Test
    public void headersMatchTheSheetContract() {
        assertEquals(Arrays.asList("Mã", "Tên", "Tên khác", "Gộp cũ", "Còn nợ tôi", "Tôi còn nợ"),
            ModelV2SheetPlanner.headers(ModelV2SheetPlanner.TAB_PEOPLE));
        assertEquals(Arrays.asList("Mã", "Mã ĐB", "Tiêu đề", "Cách chia", "Phần của tôi"),
            ModelV2SheetPlanner.headers(ModelV2SheetPlanner.TAB_BILLS));
        assertEquals(Arrays.asList("Mã", "Ngày", "Người", "Mã người", "Chiều", "Loại", "Gốc",
                "Đã trả", "Còn lại", "Danh mục", "Mã ĐB gốc", "Mã bill", "Ghi chú"),
            ModelV2SheetPlanner.headers(ModelV2SheetPlanner.TAB_DEBTS));
        assertEquals(Arrays.asList("Mã", "Ngày", "Mã nợ", "Người", "Số tiền", "Mã ĐB", "Ghi chú"),
            ModelV2SheetPlanner.headers(ModelV2SheetPlanner.TAB_PAYMENTS));
    }

    @Test
    public void filtersBillsAndDebtsByYearAndCarriesOnlyOpenOldDebts() {
        Fixture f = new Fixture();
        f.person("p-an", "An");
        f.person("p-old-open", "Bình");
        f.person("p-old-closed", "Chi");
        f.debt("d-old-open", "p-old-open", DebtEntity.DIRECTION_I_OWE, DebtEntity.KIND_LOAN,
            500_000, at(2025, 5, 2, 9, 0), "tx-old-open", null);
        f.debt("d-old-closed", "p-old-closed", DebtEntity.DIRECTION_THEY_OWE,
            DebtEntity.KIND_ADVANCE, 300_000, at(2025, 6, 1, 9, 0), "tx-old-closed", null);
        f.debt("d-current", "p-an", DebtEntity.DIRECTION_THEY_OWE, DebtEntity.KIND_BILL,
            100_000, at(2026, 3, 4, 18, 5), "tx-current", "b-current");
        f.payment("pay-open", "d-old-open", 200_000, at(2026, 1, 2, 8, 0), "tx-repay");
        f.payment("pay-closed", "d-old-closed", 300_000, at(2025, 7, 1, 8, 0), "tx-repay-old");
        f.bill("b-old", "tx-old-open", "Bill cũ", "EQUAL", 100_000);
        f.bill("b-current", "tx-current", "Bữa trưa", "CUSTOM", 40_000);

        Map<String, List<List<Object>>> plan = f.plan(2026);
        assertEquals(Arrays.asList("d-old-open", "d-current"), ids(plan, ModelV2SheetPlanner.TAB_DEBTS));
        List<Object> carried = plan.get(ModelV2SheetPlanner.TAB_DEBTS).get(0);
        assertEquals("2025-05-02 09:00", carried.get(1));
        assertEquals("Tôi nợ", carried.get(4));
        assertEquals("Vay", carried.get(5));
        assertEquals(500_000L, carried.get(6));
        assertEquals(200_000L, carried.get(7));
        assertEquals(300_000L, carried.get(8));

        assertEquals(Collections.singletonList("b-current"), ids(plan, ModelV2SheetPlanner.TAB_BILLS));
        List<Object> bill = plan.get(ModelV2SheetPlanner.TAB_BILLS).get(0);
        assertEquals("Bữa trưa", bill.get(2));
        assertEquals("Tuỳ chỉnh", bill.get(3));
        assertEquals(40_000L, bill.get(4));
        assertEquals(Arrays.asList("p-an", "p-old-open"), ids(plan, ModelV2SheetPlanner.TAB_PEOPLE));
    }

    @Test
    public void loanKindLabelUsesDebtDirection() {
        Fixture f = new Fixture();
        f.person("p-an", "NGUYEN VAN A");
        f.debt("d-receivable-loan", "p-an", DebtEntity.DIRECTION_THEY_OWE,
            DebtEntity.KIND_LOAN, 400_000, at(2026, 2, 1, 9, 0), "tx-loan", null);

        List<Object> row = f.plan(2026).get(ModelV2SheetPlanner.TAB_DEBTS).get(0);
        assertEquals("Họ nợ tôi", row.get(4));
        assertEquals("Cho vay", row.get(5));
    }

    @Test
    public void paymentsUseLocalPaidYearAndCashHasEmptyTransactionId() {
        Fixture f = new Fixture();
        f.person("p-an", "An");
        f.debt("d-current", "p-an", DebtEntity.DIRECTION_THEY_OWE, DebtEntity.KIND_ADVANCE,
            400_000, at(2026, 1, 1, 8, 0), "tx-origin", null);
        f.payment("p-old", "d-current", 10_000, at(2025, 12, 31, 23, 30), "tx-old");
        f.payment("p-bank", "d-current", 20_000, at(2026, 2, 3, 10, 15), "tx-bank");
        f.payment("p-cash", "d-current", 30_000, at(2026, 2, 4, 11, 20), null);
        f.payment("p-next", "d-current", 40_000, at(2027, 1, 1, 0, 0), "tx-next");
        f.snapshot.payments.get(2).note = "Tiền mặt";

        List<List<Object>> rows = f.plan(2026).get(ModelV2SheetPlanner.TAB_PAYMENTS);
        assertEquals(Arrays.asList("p-bank", "p-cash"), column(rows, 0));
        assertEquals("2026-02-04 11:20", rows.get(1).get(1));
        assertEquals("d-current", rows.get(1).get(2));
        assertEquals("An", rows.get(1).get(3));
        assertEquals(30_000L, rows.get(1).get(4));
        assertEquals("", rows.get(1).get(5));
        assertEquals("Tiền mặt", rows.get(1).get(6));
    }

    @Test
    public void peopleIncludeEveryOpenBalanceAndFormatAliasesAndTotals() {
        Fixture f = new Fixture();
        PersonEntity an = f.person("p-an", "An");
        an.aliases = "NVA\n NGUYEN VAN AN \r\nAn Nguyễn";
        an.legacyGroup = true;
        f.person("p-unrelated", "Không liên quan");
        f.person("p-future", "Người năm sau");
        f.person("p-closed", "Đã trả hết");
        f.debt("d-an-1", "p-an", DebtEntity.DIRECTION_THEY_OWE, DebtEntity.KIND_ADVANCE,
            100_000, at(2026, 1, 1, 8, 0), "tx-1", null);
        f.debt("d-an-2", "p-an", DebtEntity.DIRECTION_THEY_OWE, DebtEntity.KIND_ADVANCE,
            50_000, at(2026, 1, 2, 8, 0), "tx-2", null);
        f.debt("d-future", "p-future", DebtEntity.DIRECTION_I_OWE, DebtEntity.KIND_LOAN,
            70_000, at(2027, 1, 1, 8, 0), "tx-future", null);
        f.debt("d-closed", "p-closed", DebtEntity.DIRECTION_THEY_OWE, DebtEntity.KIND_ADVANCE,
            20_000, at(2025, 1, 1, 8, 0), "tx-closed", null);
        f.payment("pay-an", "d-an-1", 30_000, at(2026, 2, 1, 8, 0), null);
        f.payment("pay-closed", "d-closed", 20_000, at(2026, 2, 1, 8, 0), null);

        List<List<Object>> rows = f.plan(2026).get(ModelV2SheetPlanner.TAB_PEOPLE);
        assertEquals(Arrays.asList("p-an", "p-future"), column(rows, 0));
        assertEquals("NVA, NGUYEN VAN AN, An Nguyễn", rows.get(0).get(2));
        assertEquals("TRUE", rows.get(0).get(3));
        assertEquals(120_000L, rows.get(0).get(4));
        assertEquals(0L, rows.get(0).get(5));
        assertEquals(70_000L, rows.get(1).get(5));
    }

    @Test
    public void everyDatedTabIsSortedByTimestampThenIdAndPeopleById() {
        Fixture f = new Fixture();
        f.person("p-z", "Z");
        f.person("p-a", "A");
        long early = at(2026, 1, 10, 9, 0);
        long late = at(2026, 2, 10, 9, 0);
        f.debt("d-z", "p-z", DebtEntity.DIRECTION_THEY_OWE, DebtEntity.KIND_BILL,
            10_000, late, "tx-z", "b-z");
        f.debt("d-c", "p-a", DebtEntity.DIRECTION_THEY_OWE, DebtEntity.KIND_BILL,
            10_000, early, "tx-c", "b-c");
        f.debt("d-a", "p-a", DebtEntity.DIRECTION_THEY_OWE, DebtEntity.KIND_BILL,
            10_000, early, "tx-a", "b-a");
        f.bill("b-z", "tx-z", "Z", "EQUAL", 1_000);
        f.bill("b-c", "tx-c", "C", "EQUAL", 1_000);
        f.bill("b-a", "tx-a", "A", "EQUAL", 1_000);
        f.payment("pmt-z", "d-z", 1_000, late, null);
        f.payment("pmt-c", "d-a", 1_000, early, null);
        f.payment("pmt-a", "d-c", 1_000, early, null);

        Map<String, List<List<Object>>> plan = f.plan(2026);
        assertEquals(Arrays.asList("d-a", "d-c", "d-z"), ids(plan, ModelV2SheetPlanner.TAB_DEBTS));
        assertEquals(Arrays.asList("b-a", "b-c", "b-z"), ids(plan, ModelV2SheetPlanner.TAB_BILLS));
        assertEquals(Arrays.asList("pmt-a", "pmt-c", "pmt-z"),
            ids(plan, ModelV2SheetPlanner.TAB_PAYMENTS));
        assertEquals(Arrays.asList("p-a", "p-z"), ids(plan, ModelV2SheetPlanner.TAB_PEOPLE));
        assertTrue(plan.get(ModelV2SheetPlanner.TAB_DEBTS).get(0).get(1)
            .equals(plan.get(ModelV2SheetPlanner.TAB_DEBTS).get(1).get(1)));
    }

    private static List<String> ids(Map<String, List<List<Object>>> plan, String tab) {
        return column(plan.get(tab), 0);
    }

    private static List<String> column(List<List<Object>> rows, int column) {
        java.util.ArrayList<String> result = new java.util.ArrayList<>();
        for (List<Object> row : rows) result.add((String) row.get(column));
        return result;
    }

    private static long at(int year, int month, int day, int hour, int minute) {
        return LocalDateTime.of(year, month, day, hour, minute).atZone(VIETNAM)
            .toInstant().toEpochMilli();
    }

    private static final class Fixture {
        final ModelV2Snapshot snapshot = new ModelV2Snapshot();

        PersonEntity person(String id, String name) {
            PersonEntity person = new PersonEntity();
            person.syncId = id;
            person.displayName = name;
            person.normalizedKey = name.toLowerCase(java.util.Locale.ROOT);
            person.aliases = "";
            snapshot.people.add(person);
            return person;
        }

        DebtEntity debt(String id, String personId, String direction, String kind, long principal,
                        long createdAt, String originId, String billId) {
            DebtEntity debt = new DebtEntity();
            debt.syncId = id;
            debt.personSyncId = personId;
            debt.direction = direction;
            debt.kind = kind;
            debt.principal = principal;
            debt.createdAt = createdAt;
            debt.originTransactionSyncId = originId;
            debt.billSyncId = billId;
            debt.categoryName = "Ăn uống";
            debt.note = "Ghi chú " + id;
            snapshot.debts.add(debt);
            return debt;
        }

        BillEntity bill(String id, String transactionId, String title, String mode, long myShare) {
            BillEntity bill = new BillEntity();
            bill.syncId = id;
            bill.transactionSyncId = transactionId;
            bill.title = title;
            bill.mode = mode;
            bill.myShare = myShare;
            snapshot.bills.add(bill);
            return bill;
        }

        DebtPaymentEntity payment(String id, String debtId, long amount, long paidAt,
                                  String transactionId) {
            DebtPaymentEntity payment = new DebtPaymentEntity();
            payment.syncId = id;
            payment.debtSyncId = debtId;
            payment.amount = amount;
            payment.paidAt = paidAt;
            payment.transactionSyncId = transactionId;
            payment.note = "Ghi chú " + id;
            snapshot.payments.add(payment);
            return payment;
        }

        Map<String, List<List<Object>>> plan(int year) {
            FinanceCalculatorV2 calculator = new FinanceCalculatorV2(null, snapshot);
            return ModelV2SheetPlanner.plan(year, snapshot, calculator, VIETNAM);
        }
    }
}
