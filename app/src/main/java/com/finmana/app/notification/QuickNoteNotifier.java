package com.finmana.app.notification;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.RemoteInput;
import androidx.core.content.ContextCompat;

import com.finmana.app.MoneyFormat;
import com.finmana.app.R;
import com.finmana.app.SplitTransactionActivity;
import com.finmana.app.data.Category;
import com.finmana.app.data.CategoryDao;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.SettingsStore;
import com.finmana.app.data.TransactionDao;
import com.finmana.app.data.TransactionType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class QuickNoteNotifier {
    public static final String CHANNEL_ID = "quick_note";
    public static final String KEY_NOTE = "quick_note_text";

    private static final String TAG = "QuickNoteNotifier";

    private final Context context;
    private final TransactionDao transactionDao;
    private final CategoryDao categoryDao;
    private final SettingsStore settingsStore;

    public QuickNoteNotifier(Context context, TransactionDao transactionDao,
                             CategoryDao categoryDao, SettingsStore settingsStore) {
        this.context = context.getApplicationContext();
        this.transactionDao = transactionDao;
        this.categoryDao = categoryDao;
        this.settingsStore = settingsStore;
    }

    public static void createNotificationChannel(Context context) {
        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID, "Ghi chú giao dịch", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Ghi lý do và chọn danh mục ngay sau mỗi giao dịch");
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) manager.createNotificationChannel(channel);
    }

    public void show(MoneyTransaction transaction) {
        show(transaction, false);
    }

    public void refresh(MoneyTransaction transaction) {
        show(transaction, true);
    }

    private void show(MoneyTransaction transaction, boolean onlyAlertOnce) {
        if (!settingsStore.get().quickNoteEnabled || !hasNotificationPermission(context)) return;
        createNotificationChannel(context);

        int notificationId = notificationId(transaction.id);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_finmana_notification_status)
            .setColor(NotificationVisualTheme.colorPrimary(context))
            .setContentTitle(formatTitle(transaction))
            .setContentText("Chạm để ghi lý do")
            .setSubText(transaction.category)
            .setContentIntent(createContentIntent(transaction.id, notificationId))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(onlyAlertOnce)
            .addAction(createReplyAction(transaction.id, notificationId));

        List<String> categories = getSuggestedCategories(transaction.type, 2);
        for (int i = 0; i < categories.size(); i++) {
            builder.addAction(createCategoryAction(transaction.id, categories.get(i),
                31 * notificationId + i + 1));
        }
        if (!transaction.internalTransfer) {
            Intent splitIntent = new Intent(context, SplitTransactionActivity.class)
                .putExtra(SplitTransactionActivity.EXTRA_TRANSACTION_ID, transaction.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent splitPendingIntent = PendingIntent.getActivity(context,
                31 * notificationId + 3, splitIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new NotificationCompat.Action.Builder(
                R.drawable.ic_split, "Tách", splitPendingIntent).build());
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build());
        } catch (SecurityException e) {
            Log.w(TAG, "Notification permission was revoked", e);
        }
    }

    public void cancel(long transactionId) {
        cancel(context, transactionId);
    }

    public static void cancel(Context context, long transactionId) {
        NotificationManagerCompat.from(context).cancel(notificationId(transactionId));
    }

    public static boolean hasNotificationPermission(Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
            || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED;
    }

    public static int notificationId(long transactionId) {
        return 0x51000000 + (int) (transactionId % 0x00ffffffL);
    }

    private NotificationCompat.Action createReplyAction(long transactionId, int requestCode) {
        RemoteInput remoteInput = new RemoteInput.Builder(KEY_NOTE)
            .setLabel("Ghi lý do")
            .build();
        Intent intent = new Intent(context, QuickNoteReceiver.class)
            .setAction(QuickNoteReceiver.ACTION_REPLY)
            .putExtra(QuickNoteActivity.EXTRA_TRANSACTION_ID, transactionId);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        return new NotificationCompat.Action.Builder(
            R.drawable.ic_notifications, "Ghi lý do", pendingIntent)
            .addRemoteInput(remoteInput)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .build();
    }

    private NotificationCompat.Action createCategoryAction(long transactionId, String category,
                                                            int requestCode) {
        Intent intent = new Intent(context, QuickNoteReceiver.class)
            .setAction(QuickNoteReceiver.ACTION_CATEGORY)
            .putExtra(QuickNoteActivity.EXTRA_TRANSACTION_ID, transactionId)
            .putExtra(QuickNoteReceiver.EXTRA_CATEGORY, category);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Action.Builder(
            R.drawable.ic_category, category, pendingIntent).build();
    }

    private PendingIntent createContentIntent(long transactionId, int requestCode) {
        Intent intent = new Intent(context, QuickNoteActivity.class)
            .putExtra(QuickNoteActivity.EXTRA_TRANSACTION_ID, transactionId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private List<String> getSuggestedCategories(TransactionType type, int limit) {
        List<String> result = new ArrayList<>(
            transactionDao.getMostUsedCategories(type.name(), limit));
        if (result.size() < limit) {
            for (Category category : categoryDao.getByType(type.name())) {
                if (!result.contains(category.name)) result.add(category.name);
                if (result.size() == limit) break;
            }
        }
        return result;
    }

    private String formatTitle(MoneyTransaction transaction) {
        String source = transaction.sourceName.isEmpty()
            ? transaction.sourcePackage : transaction.sourceName;
        return MoneyFormat.signed(transaction.amount,
            transaction.type == TransactionType.INCOME) + " · " + source;
    }
}
