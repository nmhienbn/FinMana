package com.finmana.app.notification;

import android.content.Context;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;

import androidx.annotation.ColorInt;
import androidx.core.content.ContextCompat;

import com.finmana.app.ThemeHelper;

final class NotificationVisualTheme {
    private NotificationVisualTheme() {
    }

    @ColorInt
    static int colorPrimary(Context context) {
        Context themedContext = new ContextThemeWrapper(
            context, ThemeHelper.getThemeResId(context));
        TypedValue value = new TypedValue();
        themedContext.getTheme().resolveAttribute(
            com.google.android.material.R.attr.colorPrimary, value, true);
        return value.resourceId != 0
            ? ContextCompat.getColor(themedContext, value.resourceId) : value.data;
    }
}
