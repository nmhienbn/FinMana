package com.finmana.app.notification;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.finmana.app.MoneyFormat;
import com.finmana.app.R;
import com.finmana.app.data.Budget;
import com.finmana.app.data.BudgetDao;
import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionDao;
import com.finmana.app.data.TransactionType;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

public final class BudgetAlertNotifier {
    public static final String CHANNEL_ID = "budget_alert";
    private static final String TAG = "BudgetAlertNotifier";

    private final Context context;
    private final BudgetDao budgetDao;
    private final TransactionDao transactionDao;

    public BudgetAlertNotifier(Context context, BudgetDao budgetDao,
                               TransactionDao transactionDao) {
        this.context = context.getApplicationContext();
        this.budgetDao = budgetDao;
        this.transactionDao = transactionDao;
    }

    public static void createNotificationChannel(Context context) {
        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID, "Cảnh báo ngân sách", NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Thông báo khi chi tiêu đạt 80% hoặc vượt ngân sách");
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) manager.createNotificationChannel(channel);
    }

    /** Call after inserting an ingested transaction. */
    public void checkAfterInsert(MoneyTransaction inserted) {
        if (inserted.type != TransactionType.EXPENSE || inserted.internalTransfer
                || inserted.personalExpenseAmount() <= 0) return;
        Budget budget = budgetDao.getByCategory(inserted.category);
        if (budget == null || budget.monthlyLimit <= 0) return;

        LocalDate today = LocalDate.now();
        ZoneId zone = ZoneId.systemDefault();
        long from = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli();
        long to = today.plusMonths(1).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli();
        if (inserted.occurredAt < from || inserted.occurredAt >= to) return;

        List<MoneyTransaction> transactions = transactionDao.getByTimeRange(from, to);
        long after = FinanceCalculator.expenseByCategory(transactions, false)
            .getOrDefault(inserted.category, 0L);
        long before = Math.max(0, after - inserted.personalExpenseAmount());
        boolean crossed100 = before < budget.monthlyLimit && after >= budget.monthlyLimit;
        long warningLimit = (long) Math.ceil(budget.monthlyLimit * 0.8);
        boolean crossed80 = before < warningLimit && after >= warningLimit;
        if (!crossed100 && !crossed80) return;
        notifyBudget(budget, after, crossed100);
    }

    private void notifyBudget(Budget budget, long spent, boolean exceeded) {
        if (!QuickNoteNotifier.hasNotificationPermission(context)) return;
        createNotificationChannel(context);
        int percent = (int) Math.floor(spent * 100.0 / budget.monthlyLimit);
        String title = exceeded ? "Đã vượt ngân sách " + budget.category
            : "Sắp đạt ngân sách " + budget.category;
        String detail = MoneyFormat.format(spent) + " / "
            + MoneyFormat.format(budget.monthlyLimit) + " · " + percent + "%";
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_finmana_notification_status)
            .setColor(NotificationVisualTheme.colorPrimary(context))
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true);
        try {
            NotificationManagerCompat.from(context).notify(
                0x42000000 | (budget.category.hashCode() & 0x00ffffff), builder.build());
        } catch (SecurityException e) {
            Log.w(TAG, "Notification permission was revoked", e);
        }
    }
}
