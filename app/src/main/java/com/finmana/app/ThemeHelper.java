package com.finmana.app;

import android.content.Context;

import androidx.appcompat.app.AppCompatDelegate;

import com.finmana.app.data.AppSettings;
import com.finmana.app.data.SettingsStore;

public final class ThemeHelper {
    private ThemeHelper() {
    }

    public static void applyTheme(Context context) {
        applyNightMode(new SettingsStore(context).get().themeMode);
    }

    public static void applyNightMode(int themeMode) {
        switch (themeMode) {
            case AppSettings.THEME_LIGHT:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
                break;
            case AppSettings.THEME_DARK:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
                break;
            default:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
                break;
        }
    }

    public static int getThemeResId(Context context) {
        switch (new SettingsStore(context).get().colorSeed) {
            case AppSettings.COLOR_BLUE:
                return R.style.Theme_FinMana_Blue;
            case AppSettings.COLOR_PURPLE:
                return R.style.Theme_FinMana_Purple;
            case AppSettings.COLOR_ORANGE:
                return R.style.Theme_FinMana_Orange;
            default:
                return R.style.Theme_FinMana;
        }
    }

    public static int getSettingsThemeResId(Context context) {
        switch (new SettingsStore(context).get().colorSeed) {
            case AppSettings.COLOR_BLUE:
                return R.style.Theme_FinMana_Settings_Blue;
            case AppSettings.COLOR_PURPLE:
                return R.style.Theme_FinMana_Settings_Purple;
            case AppSettings.COLOR_ORANGE:
                return R.style.Theme_FinMana_Settings_Orange;
            default:
                return R.style.Theme_FinMana_Settings;
        }
    }

    public static int getQuickNoteThemeResId(Context context) {
        switch (new SettingsStore(context).get().colorSeed) {
            case AppSettings.COLOR_BLUE:
                return R.style.Theme_FinMana_QuickNote_Blue;
            case AppSettings.COLOR_PURPLE:
                return R.style.Theme_FinMana_QuickNote_Purple;
            case AppSettings.COLOR_ORANGE:
                return R.style.Theme_FinMana_QuickNote_Orange;
            default:
                return R.style.Theme_FinMana_QuickNote;
        }
    }
}
