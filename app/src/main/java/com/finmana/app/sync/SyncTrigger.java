package com.finmana.app.sync;

import android.content.Context;

/** Single entry point used after local writes which mark data for Sheets synchronization. */
public final class SyncTrigger {
    private SyncTrigger() {}

    public static void onLocalChange(Context context) {
        SyncScheduler.enqueueAuto(context.getApplicationContext());
    }
}
