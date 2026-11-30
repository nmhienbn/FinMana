package com.finmana.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.core.content.ContextCompat;

import com.finmana.app.data.CategoryVisuals;
import com.google.android.material.color.MaterialColors;

/** Binds the shared emoji-and-colour category avatar without doing database work. */
public final class CategoryIcon {
    private CategoryIcon() {}

    public static void bind(TextView avatarView, String categoryName) {
        Context context = avatarView.getContext();
        String emoji = null;
        String color = null;
        if (context.getApplicationContext() instanceof FinManaApplication) {
            FinManaApplication app = (FinManaApplication) context.getApplicationContext();
            try {
                emoji = app.getRepository().categoryEmoji(categoryName);
                color = app.getRepository().categoryColorKey(categoryName);
            } catch (RuntimeException ignored) {
                // The pure visual fallback still works while category data is loading.
            }
        }
        bindPreview(avatarView, categoryName, emoji, color);
    }

    static void bindPreview(TextView avatarView, String categoryName,
                            String emoji, String colorKey) {
        avatarView.setText(CategoryVisuals.emojiFor(categoryName, emoji));
        avatarView.setGravity(Gravity.CENTER);
        avatarView.setIncludeFontPadding(false);
        avatarView.setMaxLines(1);
        avatarView.setPadding(0, 0, 0, 0);
        avatarView.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
        avatarView.setTextColor(MaterialColors.getColor(avatarView,
            com.google.android.material.R.attr.colorOnSurface));

        int sizeDp = 40;
        if (avatarView.getLayoutParams() != null && avatarView.getLayoutParams().width > 0) {
            sizeDp = Math.round(avatarView.getLayoutParams().width
                / avatarView.getResources().getDisplayMetrics().density);
        }
        avatarView.setTextSize(TypedValue.COMPLEX_UNIT_SP,
            Math.max(14, Math.min(36, sizeDp / 2f)));

        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(ContextCompat.getColor(avatarView.getContext(),
            containerColorRes(CategoryVisuals.colorKeyFor(categoryName, colorKey))));
        avatarView.setBackground(background);
    }

    static int strongColor(Context context, String categoryName) {
        String key = categoryKey(context, categoryName);
        return ContextCompat.getColor(context, strongColorRes(key));
    }

    static int containerColor(Context context, String categoryName) {
        String key = categoryKey(context, categoryName);
        return ContextCompat.getColor(context, containerColorRes(key));
    }

    static int strongColorForKey(Context context, String colorKey, String categoryName) {
        return ContextCompat.getColor(context, strongColorRes(
            CategoryVisuals.colorKeyFor(categoryName, colorKey)));
    }

    private static String categoryKey(Context context, String categoryName) {
        if (context.getApplicationContext() instanceof FinManaApplication) {
            FinManaApplication app = (FinManaApplication) context.getApplicationContext();
            try {
                return app.getRepository().categoryColorKey(categoryName);
            } catch (RuntimeException ignored) {
                // Fall through to the deterministic visual colour.
            }
        }
        return CategoryVisuals.colorKeyFor(categoryName, "");
    }

    @ColorRes
    static int strongColorRes(String colorKey) {
        return colorRes(colorKey, false);
    }

    @ColorRes
    static int containerColorRes(String colorKey) {
        return colorRes(colorKey, true);
    }

    @ColorRes
    private static int colorRes(String key, boolean container) {
        String safeKey = "gray";
        for (String candidate : CategoryVisuals.COLOR_KEYS) {
            if (candidate.equals(key)) {
                safeKey = candidate;
                break;
            }
        }
        switch (safeKey) {
            case "green": return container ? R.color.cat_green_container : R.color.cat_green;
            case "teal": return container ? R.color.cat_teal_container : R.color.cat_teal;
            case "blue": return container ? R.color.cat_blue_container : R.color.cat_blue;
            case "indigo": return container ? R.color.cat_indigo_container : R.color.cat_indigo;
            case "purple": return container ? R.color.cat_purple_container : R.color.cat_purple;
            case "pink": return container ? R.color.cat_pink_container : R.color.cat_pink;
            case "red": return container ? R.color.cat_red_container : R.color.cat_red;
            case "orange": return container ? R.color.cat_orange_container : R.color.cat_orange;
            case "amber": return container ? R.color.cat_amber_container : R.color.cat_amber;
            case "brown": return container ? R.color.cat_brown_container : R.color.cat_brown;
            default: return container ? R.color.cat_gray_container : R.color.cat_gray;
        }
    }
}
