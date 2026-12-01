package com.finmana.app.sync;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.finmana.app.AppLocale;
import com.finmana.app.BuildConfig;
import com.finmana.app.FinManaApplication;
import com.finmana.app.R;
import com.finmana.app.data.AppSettings;
import com.finmana.app.data.TransactionRepository;

import java.util.concurrent.atomic.AtomicBoolean;

/** Runs a complete sync independently from any Activity or Fragment lifecycle. */
public class SyncWorker extends Worker {
    public static final String KEY_STEP = "step";
    public static final String KEY_TOTAL = "total";
    public static final String KEY_MESSAGE = "message";
    public static final String KEY_SUMMARY = "summary";
    public static final String KEY_ERROR = "error";
    public static final String KEY_AUTO_SYNC = "auto_sync";
    private static final AtomicBoolean SYNC_RUNNING = new AtomicBoolean(false);

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        if (!SYNC_RUNNING.compareAndSet(false, true)) return Result.retry();
        FinManaApplication app = (FinManaApplication) getApplicationContext();
        Context context = AppLocale.localizedContext(app);
        boolean automatic = getInputData().getBoolean(KEY_AUTO_SYNC, false);
        try {
            if (automatic) {
                AppSettings settings = app.getSettingsStore().get();
                if (!AutoSyncPolicy.shouldEnqueue(settings,
                        SyncScheduler.isGoogleConnected(app), BuildConfig.DEMO_MODE)) {
                    return Result.success();
                }
            }
            TransactionRepository.SyncResult result = app.getRepository().syncAll(
                (step, total, message) -> setProgressAsync(new Data.Builder()
                    .putInt(KEY_STEP, step)
                    .putInt(KEY_TOTAL, total)
                    .putString(KEY_MESSAGE, message)
                    .build()));
            return Result.success(new Data.Builder()
                .putString(KEY_SUMMARY, result.summary())
                .build());
        } catch (Exception e) {
            android.util.Log.e("FinMana-Sync",
                context.getString(R.string.sync_background_failed), e);
            String message = e.getMessage() == null
                ? context.getString(R.string.sync_unable) : e.getMessage();
            if (message.length() > 200) message = message.substring(0, 200);
            boolean retryable = message.contains("HTTP 429")
                || message.matches(".*HTTP 5\\d\\d.*")
                || (!message.contains("Google API HTTP 4")
                    && (e instanceof java.io.IOException
                        || e.getCause() instanceof java.io.IOException));
            if (retryable && getRunAttemptCount() < 2) return Result.retry();
            return Result.failure(new Data.Builder().putString(KEY_ERROR, message).build());
        } finally {
            SYNC_RUNNING.set(false);
        }
    }
}
