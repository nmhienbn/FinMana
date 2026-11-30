package com.finmana.app.google;

import com.finmana.app.data.MoneyTransaction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure JVM diff between the split rows currently in an A:L tab and desired
 * local parts. Rows are matched by part id (column G), not by position.
 */
public final class SplitSheetPlanner {
    public static final int COLUMN_COUNT = 12;
    public static final int COL_TIME = 0;
    public static final int COL_TYPE = 1;
    public static final int COL_AMOUNT = 2;
    public static final int COL_CATEGORY = 3;
    public static final int COL_NOTE = 4;
    public static final int COL_PARENT_ID = 5;
    public static final int COL_PART_ID = 6;
    public static final int COL_POSITION = 7;
    public static final int COL_ADVANCE = 8;
    public static final int COL_DEBT_PARTY = 9;
    public static final int COL_REIMBURSEMENT_FOR = 10;
    public static final int COL_DEBT_KIND = 11;

    public enum OperationType { UPDATE, APPEND, REMOVE }

    /** A raw A:L row together with its one-based spreadsheet row number. */
    public static final class ExistingRow {
        public final int sheetRowNumber;
        public final List<Object> values;

        public ExistingRow(int sheetRowNumber, List<?> values) {
            if (sheetRowNumber < 1) {
                throw new IllegalArgumentException("Sheet row numbers are one-based");
            }
            this.sheetRowNumber = sheetRowNumber;
            List<Object> copy = new ArrayList<>();
            if (values != null) copy.addAll(values);
            this.values = Collections.unmodifiableList(copy);
        }

        public String parentSyncId() {
            return text(values, COL_PARENT_ID);
        }

        public String partSyncId() {
            return text(values, COL_PART_ID);
        }
    }

    /** One transport-independent write, append, blank, or physical row deletion. */
    public static final class Operation {
        public final OperationType type;
        public final String parentSyncId;
        public final String partSyncId;
        /** One-based existing row for UPDATE/REMOVE; zero for APPEND. */
        public final int sheetRowNumber;
        /** A:L values for UPDATE/APPEND; twelve blanks for non-table REMOVE. */
        public final List<Object> values;
        /** True when REMOVE should physically delete the grid row (table mode). */
        public final boolean deleteRow;

        private Operation(OperationType type, String parentSyncId, String partSyncId,
                          int sheetRowNumber, List<Object> values, boolean deleteRow) {
            this.type = type;
            this.parentSyncId = parentSyncId;
            this.partSyncId = partSyncId;
            this.sheetRowNumber = sheetRowNumber;
            this.values = Collections.unmodifiableList(new ArrayList<>(values));
            this.deleteRow = deleteRow;
        }
    }

    public static final class Plan {
        /** Suggested execution order: in-place updates, removals, then appends. */
        public final List<Operation> operations;
        public final List<Operation> updates;
        public final List<Operation> appends;
        public final List<Operation> removals;
        public final boolean tableMode;
        /** Physical deletion row numbers in descending order; empty outside table mode. */
        public final List<Integer> deleteRows;

        private Plan(List<Operation> updates, List<Operation> appends,
                     List<Operation> removals, boolean tableMode) {
            this.updates = immutable(updates);
            this.appends = immutable(appends);
            this.removals = immutable(removals);
            this.tableMode = tableMode;
            List<Operation> all = new ArrayList<>();
            all.addAll(updates);
            all.addAll(removals);
            all.addAll(appends);
            this.operations = Collections.unmodifiableList(all);
            List<Integer> rows = new ArrayList<>();
            if (tableMode) {
                for (Operation removal : removals) rows.add(removal.sheetRowNumber);
            }
            this.deleteRows = Collections.unmodifiableList(rows);
        }

        public boolean isEmpty() {
            return operations.isEmpty();
        }

        private static List<Operation> immutable(List<Operation> source) {
            return Collections.unmodifiableList(new ArrayList<>(source));
        }
    }

    private SplitSheetPlanner() {}

    /** Table rows are physically deleted; non-table rows are blanked in place. */
    public static Plan plan(Map<String, List<ExistingRow>> existingRowsByParent,
                            Map<String, List<MoneyTransaction>> desiredPartsByParent) {
        return plan(existingRowsByParent, desiredPartsByParent, true);
    }

    /**
     * Plans only parents present in {@code desiredPartsByParent}. An empty
     * desired list therefore un-splits/removes all rows for that parent, while
     * an absent parent key leaves its existing rows untouched.
     */
    public static Plan plan(Map<String, List<ExistingRow>> existingRowsByParent,
                            Map<String, List<MoneyTransaction>> desiredPartsByParent,
                            boolean tableMode) {
        List<Operation> updates = new ArrayList<>();
        List<Operation> appends = new ArrayList<>();
        List<Operation> removals = new ArrayList<>();
        if (desiredPartsByParent == null) desiredPartsByParent = Collections.emptyMap();

        for (Map.Entry<String, List<MoneyTransaction>> entry
                : desiredPartsByParent.entrySet()) {
            String parentId = entry.getKey() == null ? "" : entry.getKey();
            List<ExistingRow> existing = existingRowsByParent == null
                ? null : existingRowsByParent.get(entry.getKey());
            if (existing == null) existing = Collections.emptyList();

            Map<String, ExistingRow> unmatchedByPartId = new LinkedHashMap<>();
            List<ExistingRow> unmatched = new ArrayList<>();
            for (ExistingRow row : existing) {
                if (row == null) continue;
                unmatched.add(row);
                String partId = row.partSyncId();
                if (!partId.isEmpty() && !unmatchedByPartId.containsKey(partId)) {
                    unmatchedByPartId.put(partId, row);
                }
            }

            Set<ExistingRow> matched = new LinkedHashSet<>();
            List<MoneyTransaction> desired = entry.getValue();
            if (desired != null) {
                for (MoneyTransaction part : desired) {
                    if (part == null || part.deleted) continue;
                    List<Object> values = rowFor(part);
                    ExistingRow old = unmatchedByPartId.get(text(part.syncId));
                    if (old == null || matched.contains(old)) {
                        appends.add(new Operation(OperationType.APPEND, parentId,
                            text(part.syncId), 0, values, false));
                        continue;
                    }
                    matched.add(old);
                    if (!sameContent(old.values, values)) {
                        updates.add(new Operation(OperationType.UPDATE, parentId,
                            text(part.syncId), old.sheetRowNumber, values, false));
                    }
                }
            }

            for (ExistingRow old : unmatched) {
                if (matched.contains(old)) continue;
                removals.add(new Operation(OperationType.REMOVE, parentId,
                    old.partSyncId(), old.sheetRowNumber,
                    tableMode ? Collections.emptyList() : blankRow(), tableMode));
            }
        }

        // Table/grid deletions must run bottom-up so remaining row numbers stay valid.
        removals.sort(Comparator.comparingInt((Operation operation) ->
            operation.sheetRowNumber).reversed());
        return new Plan(updates, appends, removals, tableMode);
    }

    /** Canonical A:L representation for one desired split part. */
    public static List<Object> rowFor(MoneyTransaction part) {
        if (part == null) throw new IllegalArgumentException("Split part is required");
        List<Object> row = new ArrayList<>(COLUMN_COUNT);
        row.add(part.occurredAt);
        row.add(part.type == null ? "" : part.type.name());
        row.add(part.amount);
        row.add(text(part.category));
        row.add(text(part.note));
        row.add(text(part.parentSyncId));
        row.add(text(part.syncId));
        row.add(part.splitPosition + 1);
        row.add(part.advancedAmount);
        row.add(text(part.debtParty));
        row.add(text(part.reimbursementForSyncId));
        row.add(text(part.debtKind));
        return row;
    }

    /** Groups raw sheet rows, assigning consecutive one-based row numbers from index zero. */
    public static Map<String, List<ExistingRow>> groupExistingRows(
            List<? extends List<?>> rows) {
        return groupExistingRows(rows, 1);
    }

    /**
     * Groups raw rows by column F. Rows without a parent id are not split rows
     * and are ignored. {@code firstSheetRowNumber} allows for a supplied slice.
     */
    public static Map<String, List<ExistingRow>> groupExistingRows(
            List<? extends List<?>> rows, int firstSheetRowNumber) {
        if (firstSheetRowNumber < 1) {
            throw new IllegalArgumentException("Sheet row numbers are one-based");
        }
        Map<String, List<ExistingRow>> result = new LinkedHashMap<>();
        if (rows == null) return result;
        for (int i = 0; i < rows.size(); i++) {
            ExistingRow row = new ExistingRow(firstSheetRowNumber + i, rows.get(i));
            String parentId = row.parentSyncId();
            if (parentId.isEmpty()) continue;
            result.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(row);
        }
        return result;
    }

    private static boolean sameContent(List<Object> existing, List<Object> desired) {
        for (int column = 0; column < COLUMN_COUNT; column++) {
            Object before = cell(existing, column);
            Object after = desired.get(column);
            if (column == COL_ADVANCE) {
                long oldAmount = amountAt(existing);
                long newAmount = amountAt(desired);
                if (GoogleSheetsUtils.parseAdvancedAmount(before, oldAmount)
                        != GoogleSheetsUtils.parseAdvancedAmount(after, newAmount)) {
                    return false;
                }
            } else if (after instanceof Number) {
                if (!sameNumber(before, (Number) after)) return false;
            } else if (!text(before).equals(text(after))) {
                return false;
            }
        }
        return true;
    }

    private static long amountAt(List<?> row) {
        Long amount = GoogleSheetsUtils.parseVndAmount(cell(row, COL_AMOUNT));
        return amount == null ? 0 : amount;
    }

    private static boolean sameNumber(Object value, Number expected) {
        if (value == null || value.toString().trim().isEmpty()) return false;
        final double actual;
        if (value instanceof Number) {
            actual = ((Number) value).doubleValue();
        } else {
            try {
                actual = Double.parseDouble(value.toString().trim());
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return Double.isFinite(actual)
            && Double.compare(actual, expected.doubleValue()) == 0;
    }

    private static Object cell(List<?> row, int column) {
        return row == null || column >= row.size() ? null : row.get(column);
    }

    private static String text(List<?> row, int column) {
        return text(cell(row, column));
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private static List<Object> blankRow() {
        return new ArrayList<>(Collections.nCopies(COLUMN_COUNT, ""));
    }
}
