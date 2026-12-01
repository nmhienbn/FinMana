package com.finmana.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.lifecycle.MutableLiveData;

public class SettingsStore {
    private static final String PREFS_NAME = "settings";
    private final SharedPreferences prefs;
    public final MutableLiveData<AppSettings> liveData = new MutableLiveData<>();

    public SettingsStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        // Notification listeners and workers create a store off the main thread;
        // setValue() would throw there and crash the process.
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            liveData.setValue(load());
        } else {
            liveData.postValue(load());
        }
    }

    public AppSettings get() {
        return load();
    }

    public void saveAi(String apiUrl, String apiKey, String model) {
        prefs.edit()
            .putString("api_url", apiUrl.trim())
            .putString("api_key", apiKey.trim())
            .putString("ai_model", model.trim())
            .apply();
        liveData.postValue(load());
    }

    public void saveGoogle(String folderId) {
        prefs.edit()
            .putString("drive_folder_id", folderId)
            .apply();
        liveData.postValue(load());
    }

    public void saveThemeMode(int themeMode) {
        prefs.edit().putInt("theme_mode", themeMode).apply();
        liveData.postValue(load());
    }

    public void saveColorSeed(String colorSeed) {
        prefs.edit().putString("color_seed", colorSeed).apply();
        liveData.postValue(load());
    }

    public void saveQuickNoteEnabled(boolean enabled) {
        prefs.edit().putBoolean("quick_note_enabled", enabled).apply();
        liveData.postValue(load());
    }

    public void saveNoteReminderEnabled(boolean enabled) {
        prefs.edit().putBoolean("note_reminder_enabled", enabled).apply();
        liveData.postValue(load());
    }

    public void saveAutoSyncOnChange(boolean enabled) {
        prefs.edit().putBoolean("auto_sync_on_change", enabled).apply();
        liveData.postValue(load());
    }

    public void saveSyncWifiOnly(boolean enabled) {
        prefs.edit().putBoolean("sync_wifi_only", enabled).apply();
        liveData.postValue(load());
    }

    public void saveSyncOnLowBattery(boolean enabled) {
        prefs.edit().putBoolean("sync_on_low_battery", enabled).apply();
        liveData.postValue(load());
    }

    public void saveOwnerNames(String ownerNames) {
        prefs.edit().putString("owner_names", ownerNames == null ? "" : ownerNames.trim()).apply();
        liveData.postValue(load());
    }

    public String getSpreadsheetIdForYear(int year) {
        return prefs.getString("sheet_" + year, "");
    }

    public void saveSpreadsheetIdForYear(int year, String sheetId) {
        prefs.edit().putString("sheet_" + year, sheetId).apply();
    }

    public boolean isModelV2SheetBackedUp(int year) {
        return prefs.getBoolean("v2_sheet_backup_" + year, false);
    }

    public void setModelV2SheetBackedUp(int year) {
        prefs.edit().putBoolean("v2_sheet_backup_" + year, true).apply();
    }

    public boolean isMonthTemplatePrepared(String spreadsheetId, int month) {
        return prefs.getBoolean("month_template_" + spreadsheetId + "_" + month, false);
    }

    public void markMonthTemplatePrepared(String spreadsheetId, int month, boolean prepared) {
        prefs.edit().putBoolean("month_template_" + spreadsheetId + "_" + month, prepared).apply();
    }

    public boolean isSheetNumberFormatApplied(String spreadsheetId, String sheetTitle,
                                              int formatVersion) {
        return prefs.getBoolean(sheetNumberFormatKey(spreadsheetId, sheetTitle, formatVersion), false);
    }

    public void markSheetNumberFormatApplied(String spreadsheetId, String sheetTitle,
                                             int formatVersion) {
        prefs.edit().putBoolean(sheetNumberFormatKey(spreadsheetId, sheetTitle, formatVersion), true).apply();
    }

    private static String sheetNumberFormatKey(String spreadsheetId, String sheetTitle,
                                               int formatVersion) {
        return "sheet_number_format_" + spreadsheetId + "_" + sheetTitle + "_" + formatVersion;
    }

    private AppSettings load() {
        return new AppSettings(
            prefs.getString("api_url", ""),
            prefs.getString("api_key", ""),
            prefs.getString("ai_model", ""),
            prefs.getString("drive_folder_id", ""),
            "",
            prefs.getInt("theme_mode", AppSettings.THEME_SYSTEM),
            prefs.getString("color_seed", AppSettings.COLOR_EMERALD),
            prefs.getBoolean("quick_note_enabled", true),
            prefs.getBoolean("note_reminder_enabled", true),
            prefs.getString("owner_names", ""),
            prefs.getBoolean("auto_sync_on_change", true),
            prefs.getBoolean("sync_wifi_only", false),
            prefs.getBoolean("sync_on_low_battery", false)
        );
    }
}
