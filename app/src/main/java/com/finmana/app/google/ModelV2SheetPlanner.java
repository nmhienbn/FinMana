package com.finmana.app.google;

import com.finmana.app.data.v2.BillEntity;
import com.finmana.app.data.v2.DebtEntity;
import com.finmana.app.data.v2.DebtPaymentEntity;
import com.finmana.app.data.v2.FinanceCalculatorV2;
import com.finmana.app.data.v2.ModelV2Snapshot;
import com.finmana.app.data.v2.PersonEntity;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Pure JVM planner for the app-to-Sheets v2 mirrors. */
public final class ModelV2SheetPlanner {
    public static final String TAB_PEOPLE = "Người";
    public static final String TAB_BILLS = "Chia bill";
    public static final String TAB_DEBTS = "Công nợ";
    public static final String TAB_PAYMENTS = "Thanh toán nợ";

    private ModelV2SheetPlanner() {}

    /** Header row per tab (Vietnamese). */
    public static List<String> headers(String tab) {
        if (TAB_PEOPLE.equals(tab)) {
            return Collections.unmodifiableList(Arrays.asList(
                "Mã", "Tên", "Tên khác", "Gộp cũ", "Còn nợ tôi", "Tôi còn nợ"));
        }
        if (TAB_BILLS.equals(tab)) {
            return Collections.unmodifiableList(Arrays.asList(
                "Mã", "Mã ĐB", "Tiêu đề", "Cách chia", "Phần của tôi"));
        }
        if (TAB_DEBTS.equals(tab)) {
            return Collections.unmodifiableList(Arrays.asList(
                "Mã", "Ngày", "Người", "Mã người", "Chiều", "Loại", "Gốc",
                "Đã trả", "Còn lại", "Danh mục", "Mã ĐB gốc", "Mã bill", "Ghi chú"));
        }
        if (TAB_PAYMENTS.equals(tab)) {
            return Collections.unmodifiableList(Arrays.asList(
                "Mã", "Ngày", "Mã nợ", "Người", "Số tiền", "Mã ĐB", "Ghi chú"));
        }
        throw new IllegalArgumentException("Unknown model v2 sheet tab: " + tab);
    }

    /**
     * Rows without headers for one yearly spreadsheet. All balances are as of the supplied
     * projection, so an old open debt carries its current payment total into the next file.
     */
    public static Map<String, List<List<Object>>> plan(int year, ModelV2Snapshot snapshot,
            FinanceCalculatorV2 calculator, ZoneId zone) {
        if (snapshot == null) snapshot = new ModelV2Snapshot();
        if (calculator == null) calculator = new FinanceCalculatorV2(null, snapshot);
        if (zone == null) throw new IllegalArgumentException("Zone is required");

        Map<String, PersonEntity> peopleById = new HashMap<>();
        for (PersonEntity person : snapshot.people) {
            if (person != null) peopleById.put(text(person.syncId), person);
        }
        Map<String, DebtEntity> debtsById = new HashMap<>();
        for (DebtEntity debt : snapshot.debts) {
            if (debt != null) debtsById.put(text(debt.syncId), debt);
        }

        List<DebtEntity> selectedDebts = selectedDebts(year, snapshot, calculator, zone);
        Map<String, Long> receivables = new HashMap<>();
        Map<String, Long> payables = new HashMap<>();
        Set<String> peopleWithBalances = new LinkedHashSet<>();
        for (DebtEntity debt : snapshot.debts) {
            if (debt == null || debt.deleted) continue;
            long remaining = calculator.remaining(debt.syncId);
            if (remaining <= 0) continue;
            String personId = text(debt.personSyncId);
            peopleWithBalances.add(personId);
            Map<String, Long> totals = DebtEntity.DIRECTION_I_OWE.equals(debt.direction)
                ? payables : receivables;
            if (DebtEntity.DIRECTION_THEY_OWE.equals(debt.direction)
                    || DebtEntity.DIRECTION_I_OWE.equals(debt.direction)) {
                totals.merge(personId, remaining, Long::sum);
            }
        }

        List<PersonEntity> selectedPeople = new ArrayList<>();
        Set<String> debtPeople = new LinkedHashSet<>();
        for (DebtEntity debt : selectedDebts) debtPeople.add(text(debt.personSyncId));
        for (PersonEntity person : snapshot.people) {
            if (person == null) continue;
            String personId = text(person.syncId);
            if (debtPeople.contains(personId) || peopleWithBalances.contains(personId)) {
                selectedPeople.add(person);
            }
        }
        selectedPeople.sort(Comparator.comparing(person -> text(person.syncId)));

        List<BillEntity> selectedBills = selectedBills(year, snapshot, zone);
        List<DebtPaymentEntity> selectedPayments = new ArrayList<>();
        for (DebtPaymentEntity payment : snapshot.payments) {
            if (payment != null && yearAt(payment.paidAt, zone) == year) {
                selectedPayments.add(payment);
            }
        }
        selectedPayments.sort(Comparator
            .comparingLong((DebtPaymentEntity payment) -> payment.paidAt)
            .thenComparing(payment -> text(payment.syncId)));

        DateTimeFormatter dates = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
            .withZone(zone);
        Map<String, List<List<Object>>> result = new LinkedHashMap<>();
        result.put(TAB_PEOPLE, peopleRows(selectedPeople, receivables, payables));
        result.put(TAB_BILLS, billRows(selectedBills));
        result.put(TAB_DEBTS, debtRows(selectedDebts, peopleById, calculator, dates));
        result.put(TAB_PAYMENTS, paymentRows(selectedPayments, debtsById, peopleById, dates));
        return result;
    }

    private static List<DebtEntity> selectedDebts(int year, ModelV2Snapshot snapshot,
            FinanceCalculatorV2 calculator, ZoneId zone) {
        List<DebtEntity> result = new ArrayList<>();
        for (DebtEntity debt : snapshot.debts) {
            if (debt == null || debt.deleted) continue;
            int debtYear = yearAt(debt.createdAt, zone);
            if (debtYear == year || (debtYear < year && calculator.remaining(debt.syncId) > 0)) {
                result.add(debt);
            }
        }
        result.sort(Comparator.comparingLong((DebtEntity debt) -> debt.createdAt)
            .thenComparing(debt -> text(debt.syncId)));
        return result;
    }

    private static List<BillEntity> selectedBills(int year, ModelV2Snapshot snapshot, ZoneId zone) {
        Map<String, Long> billDates = new HashMap<>();
        for (DebtEntity debt : snapshot.debts) {
            if (debt == null || text(debt.billSyncId).isEmpty()) continue;
            String billId = text(debt.billSyncId);
            Long previous = billDates.get(billId);
            if (previous == null || debt.createdAt < previous) billDates.put(billId, debt.createdAt);
        }

        List<BillEntity> result = new ArrayList<>();
        Map<String, Long> selectedDates = new HashMap<>();
        for (BillEntity bill : snapshot.bills) {
            if (bill == null) continue;
            Long date = billDates.get(text(bill.syncId));
            if (date == null) {
                // Custom v2 data may omit the redundant bill id while retaining its transaction id.
                for (DebtEntity debt : snapshot.debts) {
                    if (debt == null || !text(debt.originTransactionSyncId)
                            .equals(text(bill.transactionSyncId))) continue;
                    if (date == null || debt.createdAt < date) date = debt.createdAt;
                }
            }
            if (date != null && yearAt(date, zone) == year) {
                result.add(bill);
                selectedDates.put(text(bill.syncId), date);
            }
        }
        result.sort(Comparator.comparingLong((BillEntity bill) -> selectedDates.get(text(bill.syncId)))
            .thenComparing(bill -> text(bill.syncId)));
        return result;
    }

    private static List<List<Object>> peopleRows(List<PersonEntity> people,
            Map<String, Long> receivables, Map<String, Long> payables) {
        List<List<Object>> rows = new ArrayList<>();
        for (PersonEntity person : people) {
            String personId = text(person.syncId);
            rows.add(Arrays.<Object>asList(personId, text(person.displayName), aliases(person.aliases),
                person.legacyGroup ? "TRUE" : "FALSE", amount(receivables, personId),
                amount(payables, personId)));
        }
        return rows;
    }

    private static List<List<Object>> billRows(List<BillEntity> bills) {
        List<List<Object>> rows = new ArrayList<>();
        for (BillEntity bill : bills) {
            rows.add(Arrays.<Object>asList(text(bill.syncId), text(bill.transactionSyncId),
                text(bill.title), "EQUAL".equals(bill.mode) ? "Chia đều" : "Tuỳ chỉnh",
                bill.myShare));
        }
        return rows;
    }

    private static List<List<Object>> debtRows(List<DebtEntity> debts,
            Map<String, PersonEntity> peopleById, FinanceCalculatorV2 calculator,
            DateTimeFormatter dates) {
        List<List<Object>> rows = new ArrayList<>();
        for (DebtEntity debt : debts) {
            PersonEntity person = peopleById.get(text(debt.personSyncId));
            long remaining = calculator.remaining(debt.syncId);
            long paid = Math.max(0, debt.principal - remaining);
            rows.add(Arrays.<Object>asList(text(debt.syncId),
                dates.format(Instant.ofEpochMilli(debt.createdAt)),
                person == null ? "" : text(person.displayName), text(debt.personSyncId),
                directionLabel(debt.direction), kindLabel(debt.direction, debt.kind), debt.principal, paid,
                remaining, text(debt.categoryName), text(debt.originTransactionSyncId),
                text(debt.billSyncId), text(debt.note)));
        }
        return rows;
    }

    private static List<List<Object>> paymentRows(List<DebtPaymentEntity> payments,
            Map<String, DebtEntity> debtsById, Map<String, PersonEntity> peopleById,
            DateTimeFormatter dates) {
        List<List<Object>> rows = new ArrayList<>();
        for (DebtPaymentEntity payment : payments) {
            DebtEntity debt = debtsById.get(text(payment.debtSyncId));
            PersonEntity person = debt == null ? null : peopleById.get(text(debt.personSyncId));
            rows.add(Arrays.<Object>asList(text(payment.syncId),
                dates.format(Instant.ofEpochMilli(payment.paidAt)), text(payment.debtSyncId),
                person == null ? "" : text(person.displayName), payment.amount,
                text(payment.transactionSyncId), text(payment.note)));
        }
        return rows;
    }

    private static String directionLabel(String direction) {
        if (DebtEntity.DIRECTION_THEY_OWE.equals(direction)) return "Họ nợ tôi";
        if (DebtEntity.DIRECTION_I_OWE.equals(direction)) return "Tôi nợ";
        return "";
    }

    private static String kindLabel(String direction, String kind) {
        if (DebtEntity.KIND_BILL.equals(kind)) return "Chia bill";
        if (DebtEntity.KIND_ADVANCE.equals(kind)) return "Ứng hộ";
        if (DebtEntity.KIND_PAID_FOR_ME.equals(kind)) return "Trả hộ tôi";
        if (DebtEntity.KIND_LOAN.equals(kind)) {
            return DebtEntity.DIRECTION_THEY_OWE.equals(direction) ? "Cho vay" : "Vay";
        }
        return "";
    }

    private static String aliases(String aliases) {
        if (aliases == null || aliases.trim().isEmpty()) return "";
        StringBuilder result = new StringBuilder();
        for (String alias : aliases.split("\\r\\n|\\r|\\n")) {
            String value = alias.trim();
            if (value.isEmpty()) continue;
            if (result.length() > 0) result.append(", ");
            result.append(value);
        }
        return result.toString();
    }

    private static long amount(Map<String, Long> totals, String personId) {
        Long value = totals.get(personId);
        return value == null ? 0 : value;
    }

    private static int yearAt(long timestamp, ZoneId zone) {
        return Instant.ofEpochMilli(timestamp).atZone(zone).getYear();
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
