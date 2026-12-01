package com.finmana.app.sync;

import com.finmana.app.data.AppSettings;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AutoSyncPolicyTest {
    @Test
    public void enqueueRequiresEnabledConnectedAndNotDemo() {
        assertTrue(AutoSyncPolicy.shouldEnqueue(settings(true, false, false), true, false));
        assertTrue(AutoSyncPolicy.shouldEnqueue(settings(true, false, false, ""), true, false));
        assertFalse(AutoSyncPolicy.shouldEnqueue(settings(false, false, false), true, false));
        assertFalse(AutoSyncPolicy.shouldEnqueue(settings(true, false, false), false, false));
        assertFalse(AutoSyncPolicy.shouldEnqueue(settings(true, false, false), true, true));
        assertFalse(AutoSyncPolicy.shouldEnqueue(null, true, false));
    }

    @Test
    public void networkAndBatteryConstraintsFollowOptions() {
        AppSettings defaults = settings(true, false, false);
        assertFalse(AutoSyncPolicy.requiresUnmetered(defaults));
        assertTrue(AutoSyncPolicy.requiresBatteryNotLow(defaults));

        AppSettings constrained = settings(true, true, false);
        assertTrue(AutoSyncPolicy.requiresUnmetered(constrained));
        assertTrue(AutoSyncPolicy.requiresBatteryNotLow(constrained));

        AppSettings lowBatteryAllowed = settings(true, false, true);
        assertFalse(AutoSyncPolicy.requiresUnmetered(lowBatteryAllowed));
        assertFalse(AutoSyncPolicy.requiresBatteryNotLow(lowBatteryAllowed));
    }

    private static AppSettings settings(boolean autoSync, boolean wifiOnly,
                                        boolean syncOnLowBattery) {
        return settings(autoSync, wifiOnly, syncOnLowBattery, "configured-folder");
    }

    private static AppSettings settings(boolean autoSync, boolean wifiOnly,
                                        boolean syncOnLowBattery, String folderId) {
        return new AppSettings("", "", "", folderId, "", AppSettings.THEME_SYSTEM,
            AppSettings.COLOR_EMERALD, true, true, "", autoSync, wifiOnly, syncOnLowBattery);
    }
}
