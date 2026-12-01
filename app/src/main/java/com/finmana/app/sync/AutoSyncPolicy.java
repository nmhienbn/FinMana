package com.finmana.app.sync;

import com.finmana.app.data.AppSettings;

/** Plain-Java decisions for automatic sync, kept independent from Android and WorkManager. */
public final class AutoSyncPolicy {
    private AutoSyncPolicy() {}

    public static boolean shouldEnqueue(AppSettings settings, boolean connected, boolean demo) {
        return settings != null
            && !demo
            && settings.autoSyncOnChange
            && connected;
    }

    public static boolean requiresUnmetered(AppSettings settings) {
        return settings != null && settings.syncWifiOnly;
    }

    public static boolean requiresBatteryNotLow(AppSettings settings) {
        return settings == null || !settings.syncOnLowBattery;
    }
}
