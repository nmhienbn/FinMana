package com.finmana.app.data.v2;

import com.finmana.app.data.DebtNames;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Converts legacy rows to v2 without importing Android or Room classes. */
public final class LegacyProjector {
    private static final String MANUAL_SOURCE = "manual";
    private static final String CASH_REPAYMENT_CATEGORY = "Trả nợ";

    private LegacyProjector() {}

    /**
     * Projects all active legacy rows. Existing people are copied into the snapshot so their
     * ids, names and aliases survive every rebuild; referenced people retain their syncIds.
     */
    public static ModelV2Snapshot project(List<MoneyTransaction> legacy,
                                          List<PersonEntity> existingPeople) {
        ModelV2Snapshot snapshot = new ModelV2Snapshot();
        List<MoneyTransaction> rows = activeRows(legacy);
        Map<String, MoneyTransaction> rowsById = new HashMap<>();
        Map<String, List<MoneyTransaction>> partsByParent = new HashMap<>();
        for (MoneyTransaction row : rows) {
            rowsById.put(text(row.syncId), row);
            if (row.isSplitPart()) {
                partsByParent.computeIfAbsent(text(row.parentSyncId), ignored -> new ArrayList<>())
                    .add(row);
            }
        }
        Comparator<MoneyTransaction> partOrder = Comparator
            .comparingInt((MoneyTransaction row) -> row.splitPosition)
            .thenComparing(row -> text(row.syncId));
        for (List<MoneyTransaction> parts : partsByParent.values()) parts.sort(partOrder);

        Map<String, PersonEntity> peopleByKey = copyExistingPeople(snapshot, existingPeople);
        Set<String> ledgerIds = new LinkedHashSet<>();
        Set<String> billParents = new LinkedHashSet<>();
        Map<String, DebtEntity> debtByLegacySourceId = new HashMap<>();

        for (MoneyTransaction row : rows) {
            if (row.isSplitPart()) {
                TransactionSplitEntity split = new TransactionSplitEntity();
                split.syncId = splitId(row.syncId);
                split.transactionSyncId = text(row.parentSyncId);
                split.categoryName = text(row.category);
                split.amount = row.amount;
                split.note = text(row.note);
                split.position = row.splitPosition;
                snapshot.splits.add(split);
            } else if (!row.isPayable() && !isFakeManualCash(row, partsByParent)) {
                ledgerIds.add(text(row.syncId));
            }
        }

        for (MoneyTransaction parent : rows) {
            if (parent.isSplitPart()) continue;
            List<MoneyTransaction> parts = partsByParent.get(text(parent.syncId));
            if (!isShareBill(parent, parts)) continue;

            billParents.add(text(parent.syncId));
            BillEntity bill = new BillEntity();
            bill.syncId = billId(parent.syncId);
            bill.transactionSyncId = text(parent.syncId);
            bill.title = text(parent.note);
            bill.mode = equalFriendShares(parts) ? "EQUAL" : "CUSTOM";
            for (MoneyTransaction part : parts) {
                if (part.advancedAmount <= 0) bill.myShare += part.amount;
            }
            snapshot.bills.add(bill);
        }

        for (MoneyTransaction row : rows) {
            boolean payable = row.isPayable() && !row.isSplitPart();
            boolean advance = row.type == TransactionType.EXPENSE && row.advancedAmount > 0;
            if (!payable && !advance) continue;

            String party = DebtNames.displayName(row.debtParty);
            PersonEntity person = personFor(party, peopleByKey, snapshot);
            DebtEntity debt = new DebtEntity();
            debt.syncId = debtId(row.syncId);
            debt.personSyncId = person.syncId;
            debt.principal = payable ? Math.max(0, row.debtPrincipalAmount())
                : row.advancedAmount;
            debt.createdAt = row.occurredAt;
            debt.categoryName = text(row.category);
            debt.note = text(row.note);
            debt.deleted = false;
            if (payable) {
                debt.direction = DebtEntity.DIRECTION_I_OWE;
                debt.kind = MoneyTransaction.DEBT_KIND_PAYABLE_PAID_FOR_ME.equals(row.debtKind)
                    ? DebtEntity.KIND_PAID_FOR_ME : DebtEntity.KIND_LOAN;
                debt.originTransactionSyncId = text(row.syncId);
            } else {
                boolean partOfBill = row.isSplitPart()
                    && billParents.contains(text(row.parentSyncId));
                debt.direction = DebtEntity.DIRECTION_THEY_OWE;
                debt.kind = MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN.equals(row.debtKind)
                    ? DebtEntity.KIND_LOAN : partOfBill ? DebtEntity.KIND_BILL : DebtEntity.KIND_ADVANCE;
                debt.originTransactionSyncId = row.isSplitPart()
                    ? text(row.parentSyncId) : text(row.syncId);
                debt.splitSyncId = row.isSplitPart() ? splitId(row.syncId) : null;
                debt.billSyncId = partOfBill ? billId(row.parentSyncId) : null;
            }
            snapshot.debts.add(debt);
            debtByLegacySourceId.put(text(row.syncId), debt);
        }

        for (MoneyTransaction row : rows) {
            if (!row.isRepayment()) continue;
            DebtEntity debt = debtByLegacySourceId.get(text(row.reimbursementForSyncId));
            if (debt == null) continue;

            // Multi-target RepaymentAllocator results are already persisted as one linked split
            // child per allocation. Reading each child directly preserves those exact amounts;
            // allocating the parent again would apply FIFO a second time and lose the targets.
            DebtPaymentEntity payment = new DebtPaymentEntity();
            payment.syncId = paymentId(row.syncId, debt.syncId);
            payment.debtSyncId = debt.syncId;
            MoneyTransaction root = row;
            if (row.isSplitPart()) {
                MoneyTransaction parent = rowsById.get(text(row.parentSyncId));
                if (parent != null) root = parent;
            }
            payment.transactionSyncId = isFakeManualCash(root, partsByParent)
                ? null : text(row.syncId);
            payment.amount = row.amount;
            payment.paidAt = row.occurredAt;
            payment.note = text(row.note);
            snapshot.payments.add(payment);
        }

        sort(snapshot);
        snapshot.ledgerTransactionSyncIds.addAll(ledgerIds);
        snapshot.ledgerTransactionSyncIds.sort(String::compareTo);
        return snapshot;
    }

    private static List<MoneyTransaction> activeRows(List<MoneyTransaction> legacy) {
        List<MoneyTransaction> rows = new ArrayList<>();
        if (legacy != null) {
            for (MoneyTransaction row : legacy) {
                if (row != null && !row.deleted) rows.add(row);
            }
        }
        rows.sort(Comparator.comparing((MoneyTransaction row) -> text(row.syncId))
            .thenComparingLong(row -> row.occurredAt).thenComparingLong(row -> row.id));
        return rows;
    }

    private static Map<String, PersonEntity> copyExistingPeople(ModelV2Snapshot snapshot,
                                                                 List<PersonEntity> existing) {
        List<PersonEntity> ordered = new ArrayList<>();
        if (existing != null) {
            for (PersonEntity person : existing) if (person != null) ordered.add(person);
        }
        ordered.sort(Comparator.comparing((PersonEntity person) -> text(person.normalizedKey))
            .thenComparing(person -> text(person.syncId)));
        Map<String, PersonEntity> byKey = new HashMap<>();
        for (PersonEntity person : ordered) {
            snapshot.people.add(person);
            byKey.putIfAbsent(personKey(person.normalizedKey, person.displayName), person);
        }
        return byKey;
    }

    private static PersonEntity personFor(String displayName,
                                          Map<String, PersonEntity> peopleByKey,
                                          ModelV2Snapshot snapshot) {
        String normalizedKey = normalizedPersonKey(displayName);
        PersonEntity existing = peopleByKey.get(normalizedKey);
        if (existing != null) return existing;

        PersonEntity person = new PersonEntity();
        person.syncId = "pp-" + normalizedKey;
        person.displayName = displayName;
        person.normalizedKey = normalizedKey;
        person.aliases = "";
        person.legacyGroup = DebtNames.splitPartyNames(displayName).size() > 1;
        snapshot.people.add(person);
        peopleByKey.put(normalizedKey, person);
        return person;
    }

    /** Unlike DebtNames.normalize, v2 identity deliberately retains Vietnamese accents. */
    private static String normalizedPersonKey(String displayName) {
        return DebtNames.displayName(displayName).toLowerCase(Locale.ROOT);
    }

    private static String personKey(String normalizedKey, String displayName) {
        String key = DebtNames.displayName(normalizedKey);
        return key.isEmpty() ? normalizedPersonKey(displayName) : key.toLowerCase(Locale.ROOT);
    }

    private static boolean isShareBill(MoneyTransaction parent, List<MoneyTransaction> parts) {
        if (parent == null || parent.type != TransactionType.EXPENSE
                || !parent.isSplitParent() || parts == null || parts.size() < 2) {
            return false;
        }
        boolean hasFullAdvance = false;
        long allocated = 0;
        for (MoneyTransaction part : parts) {
            allocated += part.amount;
            if (part.advancedAmount > 0) {
                if (part.advancedAmount != part.amount) return false;
                hasFullAdvance = true;
            }
        }
        // ShareBillPlanner emits at least two fully allocated parts, and every friend's part is
        // wholly advanced. A partially advanced part belongs to an ordinary split instead.
        return hasFullAdvance && allocated == parent.amount;
    }

    private static boolean equalFriendShares(List<MoneyTransaction> parts) {
        long first = Long.MIN_VALUE;
        for (MoneyTransaction part : parts) {
            if (part.advancedAmount <= 0) continue;
            if (first == Long.MIN_VALUE) first = part.amount;
            else if (first != part.amount) return false;
        }
        return true;
    }

    private static boolean isFakeManualCash(
        MoneyTransaction root, Map<String, List<MoneyTransaction>> partsByParent) {
        if (root == null || !MANUAL_SOURCE.equals(root.sourcePackage)) return false;
        boolean cashCategory = CASH_REPAYMENT_CATEGORY.equals(root.category);
        boolean linked = root.isRepayment();
        List<MoneyTransaction> parts = partsByParent.get(text(root.syncId));
        if (parts != null) {
            for (MoneyTransaction part : parts) {
                if (!part.isRepayment()) continue;
                linked = true;
                if (CASH_REPAYMENT_CATEGORY.equals(part.category)) cashCategory = true;
            }
        }
        return linked && cashCategory;
    }

    private static void sort(ModelV2Snapshot snapshot) {
        snapshot.people.sort(Comparator.comparing((PersonEntity item) -> text(item.normalizedKey))
            .thenComparing(item -> text(item.syncId)));
        snapshot.splits.sort(Comparator
            .comparing((TransactionSplitEntity item) -> text(item.transactionSyncId))
            .thenComparingInt(item -> item.position).thenComparing(item -> text(item.syncId)));
        snapshot.bills.sort(Comparator.comparing(item -> text(item.syncId)));
        snapshot.debts.sort(Comparator.comparing(item -> text(item.syncId)));
        snapshot.payments.sort(Comparator.comparing(item -> text(item.syncId)));
    }

    private static String splitId(String legacySyncId) {
        return "sp-" + text(legacySyncId);
    }

    private static String billId(String legacySyncId) {
        return "bl-" + text(legacySyncId);
    }

    private static String debtId(String legacySyncId) {
        return "db-" + text(legacySyncId);
    }

    private static String paymentId(String legacySyncId, String debtSyncId) {
        return "pm-" + text(legacySyncId) + "-" + text(debtSyncId);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
