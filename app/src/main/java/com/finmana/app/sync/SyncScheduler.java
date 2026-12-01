package com.finmana.app.sync;

import android.content.Context;

import androidx.lifecycle.LiveData;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.finmana.app.BuildConfig;
import com.finmana.app.FinManaApplication;
import com.finmana.app.data.AppSettings;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;

import java.util.List;
import java.util.concurrent.TimeUnit;

public final class SyncScheduler {
    public static final String UNIQUE_WORK_NAME = "finmana_google_sheets_sync";
    public static final String AUTO_UNIQUE_WORK_NAME = "finmana_auto_sync";
    private static final long BACKOFF_SECONDS = 60;

    private SyncScheduler() {}

    /** Manual sync deliberately ignores the automatic-only Wi-Fi and battery preferences. */
    public static void enqueue(Context context) {
        if (BuildConfig.DEMO_MODE) return;
        Constraints constraints = new Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build();
        OneTimeWorkRequest request = baseRequest(constraints)
            .addTag(UNIQUE_WORK_NAME)
            .build();
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request);
    }

    public static void enqueueAuto(Context context) {
        FinManaApplication app = (FinManaApplication) context.getApplicationContext();
        AppSettings settings = app.getSettingsStore().get();
        boolean connected = isGoogleConnected(context);
        if (!AutoSyncPolicy.shouldEnqueue(settings, connected, BuildConfig.DEMO_MODE)) return;

        Constraints constraints = new Constraints.Builder()
            .setRequiredNetworkType(AutoSyncPolicy.requiresUnmetered(settings)
                ? NetworkType.UNMETERED : NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(AutoSyncPolicy.requiresBatteryNotLow(settings))
            .build();
        OneTimeWorkRequest request = baseRequest(constraints)
            .setInitialDelay(30, TimeUnit.SECONDS)
            .setInputData(new Data.Builder()
                .putBoolean(SyncWorker.KEY_AUTO_SYNC, true)
                .build())
            .addTag(AUTO_UNIQUE_WORK_NAME)
            .build();
        WorkManager.getInstance(context).enqueueUniqueWork(
            AUTO_UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request);
    }

    public static void cancelAuto(Context context) {
        WorkManager.getInstance(context).cancelUniqueWork(AUTO_UNIQUE_WORK_NAME);
    }

    private static OneTimeWorkRequest.Builder baseRequest(Constraints constraints) {
        return new OneTimeWorkRequest.Builder(SyncWorker.class)
            .setConstraints(constraints)
            // Sheets read quotas reset by minute, so the default ~30s backoff is too short for 429.
            .setBackoffCriteria(BackoffPolicy.LINEAR, BACKOFF_SECONDS, TimeUnit.SECONDS);
    }

    static boolean isGoogleConnected(Context context) {
        GoogleSignInAccount account = GoogleSignIn.getLastSignedInAccount(context);
        return account != null && account.getEmail() != null;
    }

    public static LiveData<List<WorkInfo>> observe(Context context) {
        return WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkLiveData(UNIQUE_WORK_NAME);
    }
}
