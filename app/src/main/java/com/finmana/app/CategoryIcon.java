package com.finmana.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;

import androidx.annotation.ColorRes;
import androidx.core.content.ContextCompat;

import com.finmana.app.data.CategoryVisuals;

/** Binds the shared Lucide-icon-and-colour category avatar without doing database work. */
public final class CategoryIcon {
    private CategoryIcon() {}

    public static void bind(ImageView avatarView, String categoryName) {
        Context context = avatarView.getContext();
        String iconKey = null;
        String color = null;
        if (context.getApplicationContext() instanceof FinManaApplication) {
            FinManaApplication app = (FinManaApplication) context.getApplicationContext();
            try {
                iconKey = app.getRepository().categoryIconKey(categoryName);
                color = app.getRepository().categoryColorKey(categoryName);
            } catch (RuntimeException ignored) {
                // The pure visual fallback still works while category data is loading.
            }
        }
        bindPreview(avatarView, categoryName, iconKey, color);
    }

    static void bindPreview(ImageView avatarView, String categoryName,
                            String iconKey, String colorKey) {
        String safeColor = CategoryVisuals.colorKeyFor(categoryName, colorKey);
        String safeIcon = CategoryVisuals.iconKeyFor(iconKey, categoryName);
        avatarView.setImageResource(CategoryIconDrawables.forKey(safeIcon));
        avatarView.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(
            avatarView.getContext(), strongColorRes(safeColor))));
        avatarView.setScaleType(ImageView.ScaleType.FIT_CENTER);

        int sizePx = 0;
        if (avatarView.getLayoutParams() != null) {
            int width = avatarView.getLayoutParams().width;
            int height = avatarView.getLayoutParams().height;
            sizePx = width > 0 && height > 0 ? Math.min(width, height) : Math.max(width, height);
        }
        if (sizePx <= 0) sizePx = Math.min(avatarView.getWidth(), avatarView.getHeight());
        if (sizePx <= 0) {
            sizePx = Math.round(40 * avatarView.getResources().getDisplayMetrics().density);
        }
        int padding = Math.round(sizePx * 0.225f);
        avatarView.setPadding(padding, padding, padding, padding);

        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(ContextCompat.getColor(avatarView.getContext(),
            containerColorRes(safeColor)));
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
