package com.finmana.app;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.InsetDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.widget.TextViewCompat;

import com.finmana.app.data.Category;
import com.finmana.app.data.CategoryVisuals;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.TransactionType;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Exposed dropdown for picking a category. Shows built-in names with their localized labels,
 * sorted alphabetically ("Chưa phân loại" first), and ends with an add-category row that
 * creates a category usable for both transaction types and selects it. Callers receive the canonical
 * (stored) name, never the display label.
 */
public final class CategoryDropdown {
    public interface OnSelected {
        void onSelected(String canonicalName);
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private CategoryDropdown() {}

    /** Canonical names, de-duplicated, "Chưa phân loại" first, then by localized label. */
    public static List<String> sortedNames(Context context, Collection<String> names) {
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String name : names) {
            if (name != null && !name.trim().isEmpty()) unique.add(name.trim());
        }
        List<String> result = new ArrayList<>(unique);
        Collator collator = Collator.getInstance(currentLocale(context));
        collator.setStrength(Collator.SECONDARY);
        result.sort((left, right) -> {
            boolean leftUncategorized = SplitSupport.UNCATEGORIZED.equals(left);
            boolean rightUncategorized = SplitSupport.UNCATEGORIZED.equals(right);
            if (leftUncategorized != rightUncategorized) return leftUncategorized ? -1 : 1;
            return collator.compare(DisplayLabels.category(context, left),
                DisplayLabels.category(context, right));
        });
        return result;
    }

    /**
     * Binds {@code view} to the given categories of {@code type}. {@code selected} may be null.
     * Choosing the add row opens a dialog; the new category is saved and selected.
     */
    public static void bind(MaterialAutoCompleteTextView view, TransactionType type,
                            Collection<String> canonicalNames, String selected,
                            OnSelected onSelected) {
        Context context = view.getContext();
        List<String> names = new ArrayList<>(canonicalNames);
        if (selected != null && !selected.trim().isEmpty()) names.add(selected);
        List<String> sorted = sortedNames(context, names);

        List<String> labels = new ArrayList<>();
        for (String name : sorted) labels.add(DisplayLabels.category(context, name));
        labels.add(context.getString(R.string.add_category));
        int addPosition = labels.size() - 1;

        String selectedName = selected == null ? null : selected.trim();
        int selectedPosition = selectedName == null ? -1 : sorted.indexOf(selectedName);
        view.setAdapter(new Adapter(context, labels, sorted, addPosition, selectedPosition));
        configurePopup(view, labels.size());
        view.setText(selected == null || selected.trim().isEmpty() ? ""
            : DisplayLabels.category(context, selected), false);
        view.setOnItemClickListener((parent, item, position, id) -> {
            if (position == addPosition) {
                // Keep showing the previous choice until a new category is actually created.
                view.setText(selected == null || selected.trim().isEmpty() ? ""
                    : DisplayLabels.category(context, selected), false);
                showAddDialog(context, type, sorted, created -> {
                    List<String> updated = new ArrayList<>(canonicalNames);
                    updated.add(created);
                    bind(view, type, updated, created, onSelected);
                    onSelected.onSelected(created);
                });
                return;
            }
            String chosen = sorted.get(position);
            bind(view, type, canonicalNames, chosen, onSelected);
            onSelected.onSelected(chosen);
        });
    }

    private static void configurePopup(MaterialAutoCompleteTextView view, int itemCount) {
        float density = view.getResources().getDisplayMetrics().density;
        int verticalPadding = Math.round(8 * density);
        int rowHeight = Math.round(48 * density);

        MaterialShapeDrawable background = new MaterialShapeDrawable(
            ShapeAppearanceModel.builder().setAllCornerSizes(16 * density).build());
        background.setFillColor(ColorStateList.valueOf(MaterialColors.getColor(view,
            com.google.android.material.R.attr.colorSurfaceContainerHigh)));
        background.setElevation(4 * density);
        background.setShadowEnabled(true);
        view.setDropDownBackgroundDrawable(
            new InsetDrawable(background, 0, verticalPadding, 0, verticalPadding));

        int desiredHeight = Math.round(Math.min(itemCount, 6.5f) * rowHeight)
            + 2 * verticalPadding;
        Rect visibleFrame = new Rect();
        view.getWindowVisibleDisplayFrame(visibleFrame);
        if (visibleFrame.isEmpty()) {
            visibleFrame.set(0, 0, view.getResources().getDisplayMetrics().widthPixels,
                view.getResources().getDisplayMetrics().heightPixels);
        }
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        int availableAbove = location[1] - visibleFrame.top;
        int availableBelow = visibleFrame.bottom - location[1] - view.getHeight();
        int availableHeight = Math.max(availableAbove, availableBelow)
            - Math.abs(view.getDropDownVerticalOffset());
        view.setDropDownHeight(Math.max(1, Math.min(desiredHeight, availableHeight)));
    }

    private static void showAddDialog(Context context, TransactionType type,
                                      List<String> existing, OnSelected onCreated) {
        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_add_category, null);
        TextInputEditText editName = dialogView.findViewById(R.id.editCategoryName);
        View typeField = dialogView.findViewById(R.id.spinnerCategoryType);
        // The type is already known from the transaction; hide the type picker.
        View typeLayout = findTextInputLayout(typeField);
        if (typeLayout != null) typeLayout.setVisibility(View.GONE);

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.add_category)
            .setView(dialogView)
            .setPositiveButton(R.string.action_add, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create();
        dialog.setOnShowListener(d -> {
            editName.requestFocus();
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = editName.getText() == null ? ""
                        : editName.getText().toString().trim().replaceAll("\\s+", " ");
                    TextInputLayout layout = findTextInputLayout(editName);
                    if (name.isEmpty()) {
                        if (layout != null) {
                            layout.setError(context.getString(R.string.category_name_required));
                        }
                        return;
                    }
                    for (String current : existing) {
                        if (current.equalsIgnoreCase(name)) {
                            dialog.dismiss();
                            onCreated.onSelected(current);
                            return;
                        }
                    }
                    FinManaApplication app =
                        (FinManaApplication) context.getApplicationContext();
                    Handler main = new Handler(Looper.getMainLooper());
                    Category category = new Category(name);
                    category.emoji = CategoryVisuals.suggestEmoji(name);
                    EXECUTOR.execute(() -> {
                        try {
                            app.getRepository().saveCategory(null, category);
                            main.post(() -> {
                                if (!isDestroyed(context)) {
                                    dialog.dismiss();
                                    onCreated.onSelected(name);
                                }
                            });
                        } catch (IllegalArgumentException error) {
                            main.post(() -> {
                                if (!isDestroyed(context) && layout != null) {
                                    layout.setError(context.getString(R.string.category_name_duplicate));
                                }
                            });
                        } catch (RuntimeException error) {
                            main.post(() -> {
                                if (!isDestroyed(context) && layout != null) {
                                    layout.setError(context.getString(R.string.category_save_error));
                                }
                            });
                        }
                    });
                });
        });
        dialog.show();
    }

    private static TextInputLayout findTextInputLayout(View view) {
        View current = view;
        while (current != null) {
            if (current instanceof TextInputLayout) return (TextInputLayout) current;
            current = current.getParent() instanceof View ? (View) current.getParent() : null;
        }
        return null;
    }

    private static boolean isDestroyed(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper) {
            if (current instanceof Activity) {
                Activity activity = (Activity) current;
                return activity.isFinishing() || activity.isDestroyed();
            }
            current = ((ContextWrapper) current).getBaseContext();
        }
        return false;
    }

    private static Locale currentLocale(Context context) {
        return context.getResources().getConfiguration().getLocales().get(0);
    }

    /** Non-filtering adapter whose last row is the "+ add category" action. */
    private static final class Adapter extends NonFilteringArrayAdapter<String> {
        private static final Typeface MEDIUM_TYPEFACE =
            Typeface.create("sans-serif-medium", Typeface.NORMAL);

        private final List<String> names;
        private final int addPosition;
        private final int selectedPosition;

        Adapter(Context context, List<String> labels, List<String> names,
                int addPosition, int selectedPosition) {
            super(context, R.layout.item_dropdown_category, labels);
            this.names = names;
            this.addPosition = addPosition;
            this.selectedPosition = selectedPosition;
        }

        @NonNull
        @Override
        public View getView(int position, View convertView, @NonNull ViewGroup parent) {
            return bindRow(position, convertView, parent);
        }

        @NonNull
        @Override
        public View getDropDownView(int position, View convertView, @NonNull ViewGroup parent) {
            return bindRow(position, convertView, parent);
        }

        @NonNull
        private View bindRow(int position, View convertView, @NonNull ViewGroup parent) {
            RowHolder holder;
            if (convertView == null || !(convertView.getTag() instanceof RowHolder)) {
                convertView = LayoutInflater.from(getContext())
                    .inflate(R.layout.item_dropdown_category, parent, false);
                holder = new RowHolder(convertView);
                convertView.setTag(holder);
            } else {
                holder = (RowHolder) convertView.getTag();
            }

            String label = getItem(position);
            boolean add = position == addPosition;
            boolean selected = !add && position == selectedPosition;
            View row = holder.row;

            holder.divider.setVisibility(add ? View.VISIBLE : View.GONE);
            row.setSelected(selected);
            // An inset background replaces the view padding; restore it so recycled rows
            // keep the same alignment whether or not they were selected before.
            int start = row.getPaddingStart(), top = row.getPaddingTop();
            int end = row.getPaddingEnd(), bottom = row.getPaddingBottom();
            row.setBackgroundResource(selected ? R.drawable.bg_dropdown_category_selected : 0);
            row.setPaddingRelative(start, top, end, bottom);
            holder.label.setText(label);
            holder.label.setTextColor(MaterialColors.getColor(row, add
                ? com.google.android.material.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorOnSurface));
            holder.label.setTypeface(add ? MEDIUM_TYPEFACE
                : selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            holder.check.setVisibility(selected ? View.VISIBLE : View.GONE);

            if (add) {
                holder.avatar.setBackgroundResource(R.drawable.bg_dropdown_category_add_avatar);
                holder.avatar.setText("");
                holder.avatar.setTextColor(MaterialColors.getColor(row,
                    com.google.android.material.R.attr.colorOnPrimaryContainer));
                holder.avatar.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.ic_add, 0, 0, 0);
                TextViewCompat.setCompoundDrawableTintList(holder.avatar,
                    ColorStateList.valueOf(MaterialColors.getColor(row,
                        com.google.android.material.R.attr.colorOnPrimaryContainer)));
            } else {
                CategoryIcon.bind(holder.avatar, names.get(position));
                TextViewCompat.setCompoundDrawableTintList(holder.avatar, null);
            }
            return convertView;
        }

    }

    private static final class RowHolder {
        final View divider;
        final View row;
        final TextView avatar;
        final TextView label;
        final ImageView check;

        RowHolder(View view) {
            divider = view.findViewById(R.id.dropdownCategoryDivider);
            row = view.findViewById(R.id.dropdownCategoryRow);
            avatar = view.findViewById(R.id.dropdownCategoryAvatar);
            label = view.findViewById(R.id.dropdownCategoryLabel);
            check = view.findViewById(R.id.dropdownCategoryCheck);
        }
    }
}
