package com.finmana.app;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.widget.TextViewCompat;

import com.finmana.app.data.Category;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.TransactionType;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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
 * sorted alphabetically ("Chưa phân loại" first), and ends with a "+ Thêm danh mục" row that
 * creates a category of the given type and selects it. Callers always receive the canonical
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

        view.setAdapter(new Adapter(context, labels, addPosition));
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
                    dialog.dismiss();
                    for (String current : existing) {
                        if (current.equalsIgnoreCase(name)) {
                            onCreated.onSelected(current);
                            return;
                        }
                    }
                    FinManaApplication app =
                        (FinManaApplication) context.getApplicationContext();
                    Handler main = new Handler(Looper.getMainLooper());
                    EXECUTOR.execute(() -> {
                        app.getRepository().insertCategory(new Category(name, type));
                        main.post(() -> {
                            if (!isDestroyed(context)) onCreated.onSelected(name);
                        });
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
        private final int addPosition;

        Adapter(Context context, List<String> labels, int addPosition) {
            super(context, R.layout.item_dropdown_category, labels);
            this.addPosition = addPosition;
        }

        @NonNull
        @Override
        public View getView(int position, View convertView, @NonNull ViewGroup parent) {
            TextView row = (TextView) super.getView(position, convertView, parent);
            boolean add = position == addPosition;
            int color = MaterialColors.getColor(row, add
                ? androidx.appcompat.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorOnSurface);
            row.setTextColor(color);
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(add ? R.drawable.ic_add : 0, 0, 0, 0);
            row.setCompoundDrawablePadding(add
                ? row.getResources().getDimensionPixelSize(R.dimen.category_add_icon_padding) : 0);
            TextViewCompat.setCompoundDrawableTintList(row, add ? ColorStateList.valueOf(color) : null);
            return row;
        }
    }
}
