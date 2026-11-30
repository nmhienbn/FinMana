package com.finmana.app.sync;

import android.content.Context;

import androidx.lifecycle.LiveData;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.finmana.app.BuildConfig;

import java.util.List;
import java.util.concurrent.TimeUnit;

public final class SyncScheduler {
    public static final String UNIQUE_WORK_NAME = "finmana_google_sheets_sync";

    private SyncScheduler() {}

    public static void enqueue(Context context) {
        if (BuildConfig.DEMO_MODE) return;
        Constraints constraints = new Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(SyncWorker.class)
            .setConstraints(constraints)
            // Quota đọc của Sheets reset theo phút nên backoff mặc định (~30s) là
            // không đủ khi bị 429; chờ ít nhất 60s trước khi retry.
            .setBackoffCriteria(BackoffPolicy.LINEAR, 60, TimeUnit.SECONDS)
            .addTag(UNIQUE_WORK_NAME)
            .build();
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request);
    }

    public static LiveData<List<WorkInfo>> observe(Context context) {
        return WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkLiveData(UNIQUE_WORK_NAME);
    }
}
