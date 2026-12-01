package com.finmana.app.data.importer;

import java.util.List;

/** Detects common Vietnamese and bilingual bank-statement headers. */
public final class StatementLayoutDetector {
    private static final String[] DATE = {
        "ngay giao dich", "trans.date", "transaction date", "ngay gd",
        "ngay thuc hien", "posting date", "ngay"
    };
    private static final String[] DEBIT = {
        "phat sinh no", "ghi no", "debit", "so tien no", "rut ra", "tien ra"
    };
    private static final String[] CREDIT = {
        "phat sinh co", "ghi co", "credit", "so tien co", "gui vao", "tien vao"
    };
    private static final String[] AMOUNT = {"so tien", "amount"};
    private static final String[] DESCRIPTION = {
        "dien giai", "noi dung", "description", "mo ta", "chi tiet giao dich"
    };
    private static final String[] REFERENCE = {
        "so tham chieu", "reference", "so but toan", "ma tham chieu",
        "transaction no", "so giao dich", "ma giao dich"
    };
    private static final String[] COUNTERPARTY = {
        "ten doi ung", "correspondent name", "don vi thu huong", "don vi chuyen",
        "ten nguoi", "beneficiary", "nguoi nhan"
    };
    private static final String[] COUNTERPARTY_BANK = {
        "ngan hang doi ung", "correspondent bank", "ngan hang doi tac",
        "ngan hang thu huong", "beneficiary bank", "ngan hang"
    };

    private StatementLayoutDetector() {
    }

    public static StatementLayout detect(List<List<String>> rows, String fileName) {
        if (rows == null) return null;
        int rowLimit = Math.min(60, rows.size());
        for (int i = 0; i < rowLimit; i++) {
            List<String> row = rows.get(i);
            // A preceding metadata row must not become the header merely because the
            // following row contains the real labels.
            if (!containsAny(row, DATE) || !containsAnyMoney(row)) continue;

            List<String> next = i + 1 < rows.size() ? rows.get(i + 1) : null;
            int columns = Math.max(size(row), size(next));
            String[] labels = new String[columns];
            for (int c = 0; c < columns; c++) {
                labels[c] = (TextNorm.norm(cell(row, c)) + " "
                    + TextNorm.norm(cell(next, c))).trim();
            }

            boolean[] used = new boolean[columns];
            StatementLayout layout = new StatementLayout();
            layout.dateCol = findColumn(labels, DATE, used);
            layout.debitCol = findColumn(labels, DEBIT, used);
            layout.creditCol = findColumn(labels, CREDIT, used);
            if (layout.debitCol < 0 && layout.creditCol < 0) {
                layout.amountCol = findColumn(labels, AMOUNT, used);
            }
            layout.descriptionCol = findColumn(labels, DESCRIPTION, used);
            layout.referenceCol = findColumn(labels, REFERENCE, used);
            layout.counterpartyCol = findColumn(labels, COUNTERPARTY, used);
            layout.counterpartyBankCol = findColumn(labels, COUNTERPARTY_BANK, used);
            if (layout.dateCol < 0 || !((layout.debitCol >= 0 && layout.creditCol >= 0)
                    || layout.amountCol >= 0)) {
                continue;
            }
            layout.headerRow = i;
            layout.dataStartRow = i + 1;
            layout.bankKey = detectBank(rows, fileName);
            return layout;
        }
        return null;
    }

    private static int findColumn(String[] labels, String[] keywords, boolean[] used) {
        // Keyword priority is deliberately outermost: a later keyword in an earlier
        // column must not displace a higher-priority header.
        for (String keyword : keywords) {
            for (int c = 0; c < labels.length; c++) {
                if (!used[c] && labels[c].contains(keyword)) {
                    used[c] = true;
                    return c;
                }
            }
        }
        return -1;
    }

    private static boolean containsAnyMoney(List<String> row) {
        return containsAny(row, DEBIT) || containsAny(row, CREDIT) || containsAny(row, AMOUNT);
    }

    private static boolean containsAny(List<String> row, String[] keywords) {
        for (int c = 0; c < size(row); c++) {
            String label = TextNorm.norm(cell(row, c));
            for (String keyword : keywords) {
                if (label.contains(keyword)) return true;
            }
        }
        return false;
    }

    private static String detectBank(List<List<String>> rows, String fileName) {
        StringBuilder text = new StringBuilder(TextNorm.norm(fileName));
        int rowLimit = Math.min(20, rows.size());
        for (int i = 0; i < rowLimit; i++) {
            List<String> row = rows.get(i);
            for (int c = 0; c < size(row); c++) {
                text.append(' ').append(TextNorm.norm(cell(row, c)));
            }
        }
        String value = text.toString();
        if (value.contains("bidv") || value.contains("dau tu va phat trien")) return "bidv";
        if (value.contains("mbbank") || value.contains("mb bank")
                || value.contains("quan doi") || value.contains("military")) return "mb";
        if (value.contains("vietcombank") || value.contains("ngoai thuong")) return "vcb";
        if (value.contains("techcombank") || value.contains("ky thuong")) return "tcb";
        if (value.contains("vietinbank") || value.contains("cong thuong")) return "vietinbank";
        if (value.contains("tpbank") || value.contains("tien phong")) return "tpbank";
        if (value.contains("a chau")
                || value.matches(".*(^|[^a-z0-9])acb([^a-z0-9]|$).*")) return "acb";
        return "other";
    }

    private static String cell(List<String> row, int column) {
        return row == null || column < 0 || column >= row.size() ? "" : row.get(column);
    }

    private static int size(List<String> row) {
        return row == null ? 0 : row.size();
    }
}
