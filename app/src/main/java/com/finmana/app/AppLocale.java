package com.finmana.app;

import android.content.Context;
import android.content.res.Configuration;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

/** Resolves resources with the app's explicit per-app language for background work. */
public final class AppLocale {
    private AppLocale() {}

    public static Context localizedContext(Context context) {
        LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
        if (locales.isEmpty()) return context;
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.setLocales((android.os.LocaleList) locales.unwrap());
        return context.createConfigurationContext(configuration);
    }
}
