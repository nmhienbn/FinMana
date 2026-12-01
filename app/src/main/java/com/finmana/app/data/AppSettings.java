package com.finmana.app.data;

public class AppSettings {
    public final String apiUrl;
    public final String apiKey;
    public final String aiModel;
    public final String driveFolderId;
    public final String spreadsheetId;
    public final int themeMode;
    public final String colorSeed;
    public final boolean quickNoteEnabled;
    public final boolean noteReminderEnabled;
    public final boolean autoSyncOnChange;
    public final boolean syncWifiOnly;
    public final boolean syncOnLowBattery;
    /** Normalized statement owner names, separated by '|'. */
    public final String ownerNames;

    public static final int THEME_LIGHT = 0;
    public static final int THEME_DARK = 1;
    public static final int THEME_SYSTEM = 2;

    public static final String COLOR_EMERALD = "emerald";
    public static final String COLOR_BLUE = "blue";
    public static final String COLOR_PURPLE = "purple";
    public static final String COLOR_ORANGE = "orange";

    public AppSettings() {
        this("", "", "", "", "", THEME_SYSTEM, COLOR_EMERALD, true, true);
    }

    public AppSettings(String apiUrl, String apiKey, String aiModel,
                       String driveFolderId, String spreadsheetId,
                       int themeMode, String colorSeed,
                       boolean quickNoteEnabled, boolean noteReminderEnabled) {
        this(apiUrl, apiKey, aiModel, driveFolderId, spreadsheetId, themeMode, colorSeed,
            quickNoteEnabled, noteReminderEnabled, "", true, false, false);
    }

    public AppSettings(String apiUrl, String apiKey, String aiModel,
                       String driveFolderId, String spreadsheetId,
                       int themeMode, String colorSeed,
                       boolean quickNoteEnabled, boolean noteReminderEnabled,
                       String ownerNames) {
        this(apiUrl, apiKey, aiModel, driveFolderId, spreadsheetId, themeMode, colorSeed,
            quickNoteEnabled, noteReminderEnabled, ownerNames, true, false, false);
    }

    public AppSettings(String apiUrl, String apiKey, String aiModel,
                       String driveFolderId, String spreadsheetId,
                       int themeMode, String colorSeed,
                       boolean quickNoteEnabled, boolean noteReminderEnabled,
                       String ownerNames, boolean autoSyncOnChange,
                       boolean syncWifiOnly, boolean syncOnLowBattery) {
        this.apiUrl = apiUrl;
        this.apiKey = apiKey;
        this.aiModel = aiModel;
        this.driveFolderId = driveFolderId;
        this.spreadsheetId = spreadsheetId;
        this.themeMode = themeMode;
        this.colorSeed = colorSeed;
        this.quickNoteEnabled = quickNoteEnabled;
        this.noteReminderEnabled = noteReminderEnabled;
        this.ownerNames = ownerNames;
        this.autoSyncOnChange = autoSyncOnChange;
        this.syncWifiOnly = syncWifiOnly;
        this.syncOnLowBattery = syncOnLowBattery;
    }
}
