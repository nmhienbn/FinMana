package com.finmana.app;

import android.view.View;
import android.view.ViewGroup;

/** Shared visual and interaction state for settings features which are not available yet. */
final class SettingsControls {
    private SettingsControls() {}

    static void disableComingSoon(View row, View... controls) {
        disable(row);
        row.setAlpha(0.5f);
        for (View control : controls) disable(control);
    }

    private static void disable(View view) {
        view.setEnabled(false);
        view.setClickable(false);
        view.setFocusable(false);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) disable(group.getChildAt(i));
        }
    }
}
