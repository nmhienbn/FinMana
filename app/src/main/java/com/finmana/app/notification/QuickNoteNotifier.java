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

import com.finmana.app.AppLocale;
import com.finmana.app.BuildConfig;
import com.finmana.app.DisplayLabels;
import com.finmana.app.MoneyFormat;
import com.finmana.app.R;
import com.finmana.app.SplitTransactionActivity;
import com.finmana.app.ShareBillActivity;
import com.finmana.app.CounterpartyExtractor;
import com.finmana.app.data.Category;
import com.finmana.app.data.CategoryDao;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.RepaymentAllocator;
import com.finmana.app.data.SettingsStore;
import com.finmana.app.data.TransactionDao;
import com.finmana.app.data.TransactionType;

import java.util.ArrayList;
import java.util.List;

public class QuickNoteNotifier {
    public static final String CHANNEL_ID = "quick_note";
    public static final String KEY_NOTE = "quick_note_text";

    private static final String TAG = "QuickNoteNotifier";

    private final Context applicationContext;
    private Context context;
    private final TransactionDao transactionDao;
    private final CategoryDao categoryDao;
    private final SettingsStore settingsStore;

    public QuickNoteNotifier(Context context, TransactionDao transactionDao,
                             CategoryDao categoryDao, SettingsStore settingsStore) {
        this.applicationContext = context.getApplicationContext();
        this.context = applicationContext;
        this.transactionDao = transactionDao;
        this.categoryDao = categoryDao;
        this.settingsStore = settingsStore;
    }

    public static void createNotificationChannel(Context context) {
        Context localized = AppLocale.localizedContext(context);
        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID, localized.getString(R.string.channel_quick_note_name),
            NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(localized.getString(R.string.channel_quick_note_description));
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
        if (BuildConfig.DEMO_MODE) return;
        context = AppLocale.localizedContext(applicationContext);
        if (!settingsStore.get().quickNoteEnabled || !hasNotificationPermission(context)) return;
        createNotificationChannel(context);

        int notificationId = notificationId(transaction.id);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_finmana_notification_status)
            .setColor(NotificationVisualTheme.colorPrimary(context))
            .setContentTitle(formatTitle(transaction))
            .setContentText(context.getString(R.string.quick_note_tap_to_note))
            .setSubText(DisplayLabels.category(context, transaction.category))
            .setContentIntent(createContentIntent(transaction.id, notificationId))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(onlyAlertOnce)
            .addAction(createReplyAction(transaction.id, notificationId));

        RepaymentAllocator.MatchSuggestion suggestion = RepaymentAllocator.suggestMatch(
            CounterpartyExtractor.extract(transaction.rawNotification), transaction.type,
            transactionDao.getActiveList());
        if (suggestion != null && !transaction.isRepayment()) {
            String label = context.getString(transaction.type == TransactionType.INCOME
                ? R.string.repayment_notification_receivable : R.string.repayment_notification_payable,
                suggestion.counterparty);
            builder.addAction(new NotificationCompat.Action.Builder(R.drawable.ic_account, label,
                createContentIntent(transaction.id, 31 * notificationId + 7)).build());
        }

        List<String> categories = getSuggestedCategories(transaction.type,
            suggestion == null && transaction.type == TransactionType.INCOME ? 1 : 0);
        for (int i = 0; i < categories.size(); i++) {
            builder.addAction(createCategoryAction(transaction.id, categories.get(i),
                31 * notificationId + i + 1));
        }
        if (!transaction.internalTransfer && !transaction.isPayable()) {
            if (transaction.type == TransactionType.EXPENSE) {
                Intent shareIntent = new Intent(context, ShareBillActivity.class)
                    .putExtra(ShareBillActivity.EXTRA_TRANSACTION_ID, transaction.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent sharePendingIntent = PendingIntent.getActivity(context,
                    31 * notificationId + 4, shareIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                builder.addAction(new NotificationCompat.Action.Builder(R.drawable.ic_account,
                    context.getString(R.string.share_bill_action), sharePendingIntent).build());
            }
            Intent splitIntent = new Intent(context, SplitTransactionActivity.class)
                .putExtra(SplitTransactionActivity.EXTRA_TRANSACTION_ID, transaction.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent splitPendingIntent = PendingIntent.getActivity(context,
                31 * notificationId + 3, splitIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new NotificationCompat.Action.Builder(
                R.drawable.ic_split, context.getString(R.string.quick_note_split_action),
                splitPendingIntent).build());
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build());
        } catch (SecurityException e) {
            Log.w(TAG, context.getString(R.string.notification_permission_revoked), e);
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
            .setLabel(context.getString(R.string.quick_note_reply_label))
            .build();
        Intent intent = new Intent(context, QuickNoteReceiver.class)
            .setAction(QuickNoteReceiver.ACTION_REPLY)
            .putExtra(QuickNoteActivity.EXTRA_TRANSACTION_ID, transactionId);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        return new NotificationCompat.Action.Builder(
            R.drawable.ic_notifications, context.getString(R.string.quick_note_reply_label),
            pendingIntent)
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
            R.drawable.ic_category, DisplayLabels.category(context, category), pendingIntent).build();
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
                if (!category.appliesTo(type)) continue;
                if (!result.contains(category.name)) result.add(category.name);
                if (result.size() == limit) break;
            }
        }
        return result;
    }

    private String formatTitle(MoneyTransaction transaction) {
        String source = transaction.sourceName.isEmpty()
            ? transaction.sourcePackage : DisplayLabels.sourceName(context, transaction.sourceName);
        return context.getString(R.string.quick_note_title,
            MoneyFormat.signed(transaction.amount, transaction.type == TransactionType.INCOME),
            source);
    }
}
