package com.finmana.app.sync;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.finmana.app.AppLocale;
import com.finmana.app.FinManaApplication;
import com.finmana.app.R;
import com.finmana.app.data.TransactionRepository;

/** Runs a complete sync independently from any Activity or Fragment lifecycle. */
public class SyncWorker extends Worker {
    public static final String KEY_STEP = "step";
    public static final String KEY_TOTAL = "total";
    public static final String KEY_MESSAGE = "message";
    public static final String KEY_SUMMARY = "summary";
    public static final String KEY_ERROR = "error";

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        FinManaApplication app = (FinManaApplication) getApplicationContext();
        Context context = AppLocale.localizedContext(app);
        try {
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
        }
    }
}
