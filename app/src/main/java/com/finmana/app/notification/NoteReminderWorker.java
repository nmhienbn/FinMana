package com.finmana.app.notification;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.finmana.app.AppLocale;
import com.finmana.app.BuildConfig;
import com.finmana.app.FinManaApplication;
import com.finmana.app.MainActivity;
import com.finmana.app.R;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;

public class NoteReminderWorker extends Worker {
    public static final String UNIQUE_WORK_NAME = "finmana_note_reminder";

    private static final String CHANNEL_ID = "note_reminder";
    private static final int NOTIFICATION_ID = 0x52000001;
    private static final String TAG = "NoteReminderWorker";

    public NoteReminderWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    public static void createNotificationChannel(Context context) {
        Context localized = AppLocale.localizedContext(context);
        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID, localized.getString(R.string.channel_note_reminder_name),
            NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription(localized.getString(R.string.channel_note_reminder_description));
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) manager.createNotificationChannel(channel);
    }

    public static void schedule(Context context) {
        if (BuildConfig.DEMO_MODE) return;
        Calendar reminderTime = Calendar.getInstance();
        reminderTime.set(Calendar.HOUR_OF_DAY, 20);
        reminderTime.set(Calendar.MINUTE, 0);
        reminderTime.set(Calendar.SECOND, 0);
        reminderTime.set(Calendar.MILLISECOND, 0);
        if (reminderTime.getTimeInMillis() <= System.currentTimeMillis()) {
            reminderTime.add(Calendar.DAY_OF_YEAR, 1);
        }
        long initialDelay = reminderTime.getTimeInMillis() - System.currentTimeMillis();
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
            NoteReminderWorker.class, 1, TimeUnit.DAYS)
            .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
            .build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request);
    }

    @NonNull
    @Override
    public Result doWork() {
        if (BuildConfig.DEMO_MODE) return Result.success();
        FinManaApplication app = (FinManaApplication) getApplicationContext();
        if (!app.getSettingsStore().get().noteReminderEnabled) return Result.success();

        Calendar from = Calendar.getInstance();
        from.set(Calendar.HOUR_OF_DAY, 0);
        from.set(Calendar.MINUTE, 0);
        from.set(Calendar.SECOND, 0);
        from.set(Calendar.MILLISECOND, 0);
        Calendar to = (Calendar) from.clone();
        to.add(Calendar.DAY_OF_YEAR, 1);
        int count = app.getDatabase().transactionDao().countUncategorized(
            from.getTimeInMillis(), to.getTimeInMillis());
        if (count == 0 || !QuickNoteNotifier.hasNotificationPermission(app)) {
            return Result.success();
        }

        createNotificationChannel(app);
        Context context = AppLocale.localizedContext(app);
        Intent intent = new Intent(app, MainActivity.class)
            .putExtra("open_tab", "transactions")
            .putExtra("filter", "uncategorized")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(app, 520, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String title = context.getResources().getQuantityString(
            R.plurals.note_reminder_missing_transactions_title, count, count);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_finmana_notification_status)
            .setColor(NotificationVisualTheme.colorPrimary(app))
            .setContentTitle(title)
            .setContentText(context.getString(R.string.note_reminder_text))
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true);
        try {
            NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, notification.build());
            return Result.success();
        } catch (SecurityException e) {
            Log.w(TAG, context.getString(R.string.notification_permission_revoked), e);
            return Result.success();
        }
    }
}
