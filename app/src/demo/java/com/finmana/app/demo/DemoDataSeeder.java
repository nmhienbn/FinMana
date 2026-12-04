package com.finmana.app.demo;

import android.content.Context;

import com.finmana.app.data.AppDatabase;
import com.finmana.app.data.Budget;
import com.finmana.app.data.Category;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionDao;
import com.finmana.app.data.TransactionType;

import java.util.Calendar;
import java.util.List;

/** Deterministic, entirely fictional screenshot data. This class only exists in the demo APK. */
public final class DemoDataSeeder {
    private static final String[] BANKS = {"MB Bank", "BIDV", "Techcombank"};
    private static final String[] PACKAGES = {"com.demo.mb", "com.demo.bidv", "com.demo.tcb"};
    /** Note, category and amount stay paired so every row reads plausibly. */
    private static final String[] NOTES = {
        "Cafe sáng", "Ăn trưa", "Grab đi làm", "Mua đồ dùng", "Xem phim",
        "Tiền điện", "Chợ cuối tuần", "Trà sữa", "Gửi xe", "Sách mới",
        "Bún chả", "Đổ xăng", "Áo khoác", "Nước sinh hoạt", "Bánh mì"
    };
    private static final String[] EXPENSE_CATEGORIES = {
        "Ăn uống", "Ăn uống", "Đi lại", "Mua sắm", "Giải trí",
        "Hóa đơn", "Ăn uống", "Ăn uống", "Đi lại", "Giải trí",
        "Ăn uống", "Đi lại", "Mua sắm", "Hóa đơn", "Ăn uống"
    };
    private static final long[] EXPENSE_AMOUNTS = {
        35_000, 65_000, 48_000, 125_000, 110_000, 420_000, 285_000, 55_000, 15_000, 180_000,
        50_000, 90_000, 450_000, 160_000, 25_000
    };

    private DemoDataSeeder() {}

    /** Called reflectively by FinManaApplication so debug/release have no demo-source dependency. */
    public static void seed(Context context) {
        if (context.getSharedPreferences("demo_seed", Context.MODE_PRIVATE)
                .getBoolean("complete_v2", false)) return;
        AppDatabase database = AppDatabase.create(context);
        TransactionDao dao = database.transactionDao();
        if (!dao.getActiveList().isEmpty()) {
            context.getSharedPreferences("demo_seed", Context.MODE_PRIVATE)
                .edit().putBoolean("complete_v2", true).apply();
            return;
        }
        long now = System.currentTimeMillis();
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(now);

        // Fifty ordinary, plausible transactions over the last ~40 days, never in the future.
        for (int i = 0; i < 50; i++) {
            calendar.setTimeInMillis(now);
            calendar.add(Calendar.HOUR_OF_DAY, -(6 + i * 19));
            calendar.set(Calendar.HOUR_OF_DAY, 7 + (i * 5) % 15);
            calendar.set(Calendar.MINUTE, (i * 13) % 60);
            calendar.set(Calendar.SECOND, 0);
            calendar.set(Calendar.MILLISECOND, 0);
            if (calendar.getTimeInMillis() > now) calendar.add(Calendar.DAY_OF_MONTH, -1);
            boolean income = i % 9 == 4;
            int pick = i % NOTES.length;
            MoneyTransaction tx = base(String.format("demo-regular-%02d", i + 1),
                calendar.getTimeInMillis(),
                income ? (i % 18 == 4 ? 12_000_000 : 1_500_000) : EXPENSE_AMOUNTS[pick],
                income ? TransactionType.INCOME : TransactionType.EXPENSE, i % 3);
            tx.category = income ? (i % 18 == 4 ? "Lương" : "Thưởng") : EXPENSE_CATEGORIES[pick];
            tx.note = i % 8 == 3 ? "" : income ? (i % 18 == 4 ? "Lương tháng" : "Thưởng dự án")
                : NOTES[pick];
            tx.rawNotification = "DEMO " + BANKS[i % 3] + " GD "
                + (income ? "+" : "-") + tx.amount + " VND";
            insert(dao, tx);
        }

        sharedBill(dao, "demo-bill-hotpot", daysAgo(now, 18), 450_000,
            "Lẩu tối thứ 6", new String[]{"Minh Anh", "Quốc Bảo", "Thu Hà"},
            new long[]{100_000, 100_000, 100_000}, 150_000);
        sharedBill(dao, "demo-bill-cafe", daysAgo(now, 12), 320_000,
            "Cafe cuối tuần", new String[]{"Quốc Bảo", "Gia Huy", "Thu Hà"},
            new long[]{80_000, 80_000, 80_000}, 80_000);
        sharedBill(dao, "demo-bill-lunch", daysAgo(now, 5), 240_000,
            "Ăn trưa team", new String[]{"Minh Anh"}, new long[]{120_000}, 120_000);

        // A plain, non-debt split transaction.
        MoneyTransaction split = base("demo-split-shopping", daysAgo(now, 9), 180_000,
            TransactionType.EXPENSE, 0);
        split.category = MoneyTransaction.SPLIT_CATEGORY;
        split.note = "Mua sắm và đi lại";
        split.splitTotal = 180_000;
        insert(dao, split);
        part(dao, split, "demo-split-shopping-food", 0, 100_000, "Mua sắm", "Đồ dùng");
        part(dao, split, "demo-split-shopping-travel", 1, 80_000, "Đi lại", "Taxi về nhà");

        MoneyTransaction jacket = base("demo-refund-jacket-purchase", daysAgo(now, 20), 450_000,
            TransactionType.EXPENSE, 0);
        jacket.note = "Áo khoác Shop ABC";
        jacket.category = "Mua sắm";
        jacket.refundedAmount = 450_000;
        insert(dao, jacket);
        refund(dao, "demo-refund-jacket", daysAgo(now, 15), 450_000,
            "Hoàn tiền Shop ABC", jacket.syncId, 0);

        MoneyTransaction shoes = base("demo-refund-shoes-purchase", daysAgo(now, 12), 800_000,
            TransactionType.EXPENSE, 1);
        shoes.note = "Giày chạy";
        shoes.category = "Mua sắm";
        shoes.refundedAmount = 300_000;
        insert(dao, shoes);
        refund(dao, "demo-refund-shoes", daysAgo(now, 10), 300_000,
            "Hoàn tiền một phần", shoes.syncId, 1);

        // Reviewed incoming repayments; they never count as income.
        repayment(dao, "demo-repayment-minh", daysAgo(now, 15), 50_000,
            TransactionType.INCOME, "Minh Anh trả một phần", "demo-bill-hotpot-minh-anh", 0);
        repayment(dao, "demo-repayment-bao", daysAgo(now, 8), 80_000,
            TransactionType.INCOME, "Quốc Bảo trả cafe", "demo-bill-cafe-quoc-bao", 1);
        repayment(dao, "demo-repayment-lunch", daysAgo(now, 2), 20_000,
            TransactionType.INCOME, "Minh Anh trả tạm", "demo-bill-lunch-minh-anh", 2);

        // Two payables: one paid-for-me expense partly repaid and one cash loan.
        MoneyTransaction paidForMe = base("demo-payable-lunch", daysAgo(now, 7), 120_000,
            TransactionType.EXPENSE, 99);
        paidForMe.sourcePackage = "manual";
        paidForMe.sourceName = "Thủ công";
        paidForMe.parser = "manual";
        paidForMe.rawNotification = "";
        paidForMe.note = "Gia Huy trả hộ bữa trưa";
        paidForMe.category = "Ăn uống";
        paidForMe.debtParty = "Gia Huy";
        paidForMe.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_PAID_FOR_ME;
        insert(dao, paidForMe);
        repayment(dao, "demo-payable-lunch-repayment", daysAgo(now, 3), 50_000,
            TransactionType.EXPENSE, "Trả Gia Huy một phần", paidForMe.syncId, 1);

        MoneyTransaction loan = base("demo-payable-loan", daysAgo(now, 25), 500_000,
            TransactionType.INCOME, 99);
        loan.sourcePackage = "manual";
        loan.sourceName = "Thủ công";
        loan.parser = "manual";
        loan.rawNotification = "";
        loan.note = "Thu Hà cho vay tiền mặt";
        loan.category = "Khác (thu)";
        loan.debtParty = "Thu Hà";
        loan.debtKind = MoneyTransaction.DEBT_KIND_PAYABLE_LOAN;
        insert(dao, loan);

        MoneyTransaction transfer = base("demo-internal-transfer", daysAgo(now, 1), 1_000_000,
            TransactionType.EXPENSE, 0);
        transfer.note = "Chuyển MB sang BIDV";
        transfer.category = "Chưa phân loại";
        transfer.internalTransfer = true;
        transfer.accountFrom = "MB Bank";
        transfer.accountTo = "BIDV";
        insert(dao, transfer);

        database.budgetDao().upsert(new Budget("Ăn uống", 2_500_000));
        database.budgetDao().upsert(new Budget("Đi lại", 1_200_000));
        database.budgetDao().upsert(new Budget("Mua sắm", 1_800_000));
        List<Category> categories = database.categoryDao().getAllList();
        for (Category category : categories) {
            database.categoryDao().markSynced(category.name, category.typeStr);
        }
        context.getSharedPreferences("demo_seed", Context.MODE_PRIVATE)
            .edit().putBoolean("complete_v2", true).apply();
    }

    private static void sharedBill(TransactionDao dao, String id, long time, long total,
                                   String note, String[] friends, long[] friendAmounts, long mine) {
        MoneyTransaction parent = base(id, time, total, TransactionType.EXPENSE, 0);
        parent.category = MoneyTransaction.SPLIT_CATEGORY;
        parent.note = note;
        parent.splitTotal = total;
        insert(dao, parent);
        part(dao, parent, id + "-me", 0, mine, "Ăn uống", note);
        for (int i = 0; i < friends.length; i++) {
            MoneyTransaction part = part(dao, parent, id + "-" + slug(friends[i]), i + 1,
                friendAmounts[i], "Ăn uống", note);
            part.advancedAmount = part.amount;
            part.debtParty = friends[i];
            dao.update(part);
        }
    }

    private static MoneyTransaction part(TransactionDao dao, MoneyTransaction parent, String id,
                                         int position, long amount, String category, String note) {
        MoneyTransaction part = base(id, parent.occurredAt, amount, parent.type, 0);
        part.parentSyncId = parent.syncId;
        part.splitPosition = position;
        part.category = category;
        part.note = note;
        part.parser = "split";
        part.rawNotification = "";
        part.fingerprint = "split:" + id;
        insert(dao, part);
        return part;
    }

    private static void refund(TransactionDao dao, String id, long time, long amount,
                               String note, String target, int bank) {
        MoneyTransaction tx = base(id, time, amount, TransactionType.INCOME, bank);
        tx.category = "Khác (thu)";
        tx.note = note;
        tx.debtKind = MoneyTransaction.DEBT_KIND_REFUND;
        tx.reimbursementForSyncId = target;
        insert(dao, tx);
    }

    private static void repayment(TransactionDao dao, String id, long time, long amount,
                                  TransactionType type, String note, String target, int bank) {
        MoneyTransaction tx = base(id, time, amount, type, bank);
        tx.category = type == TransactionType.INCOME ? "Khác (thu)" : "Chưa phân loại";
        tx.note = note;
        tx.reimbursementForSyncId = target;
        insert(dao, tx);
    }

    private static MoneyTransaction base(String id, long time, long amount,
                                         TransactionType type, int bank) {
        MoneyTransaction tx = new MoneyTransaction();
        tx.syncId = id;
        tx.amount = amount;
        tx.type = type;
        tx.occurredAt = time;
        int index = bank >= 0 && bank < BANKS.length ? bank : 0;
        tx.sourcePackage = bank == 99 ? "manual" : PACKAGES[index];
        tx.sourceName = bank == 99 ? "Thủ công" : BANKS[index];
        tx.parser = "demo";
        tx.fingerprint = "demo:" + id;
        tx.rawNotification = "";
        tx.synced = true;
        return tx;
    }

    private static void insert(TransactionDao dao, MoneyTransaction tx) {
        long id = dao.insert(tx);
        if (id == -1) throw new IllegalStateException("Duplicate demo row " + tx.syncId);
        tx.id = id;
    }

    private static long daysAgo(long now, int days) {
        return now - days * 86_400_000L;
    }

    private static String slug(String value) {
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "").replace('Đ', 'D').replace('đ', 'd')
            .toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
            .replaceAll("^-|-$", "");
    }
}
