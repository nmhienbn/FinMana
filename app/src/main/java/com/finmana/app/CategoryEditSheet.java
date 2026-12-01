package com.finmana.app;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.finmana.app.data.Category;
import com.finmana.app.data.CategoryVisuals;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.TransactionType;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Editor used for both new and existing categories. */
public class CategoryEditSheet extends BottomSheetDialogFragment
        implements IconPickerSheet.OnIconPickedListener {
    interface Listener {
        void onCategoryChanged();
    }

    private static final String ARG_NEW = "new";
    private static final String ARG_ORIGINAL = "original";
    private static final String ARG_ID = "id";
    private static final String ARG_NAME = "name";
    private static final String ARG_TYPE = "type";
    private static final String ARG_ICON = "icon";
    private static final String ARG_COLOR = "color";
    private static final String ARG_USAGE = "usage";
    private static final String ARG_NAMES = "names";
    private static final String STATE_ICON = "selected_icon";
    private static final String STATE_COLOR = "selected_color";
    private static final String STATE_MANUAL = "manual_icon";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<String> categoryNames = new ArrayList<>();
    private final Map<String, ImageView> colorChecks = new HashMap<>();

    private boolean isNew;
    private boolean manualIcon;
    private boolean uncategorized;
    private boolean busy;
    private long categoryId;
    private int usageCount;
    private String originalName;
    private String selectedIcon = "";
    private String selectedColor = "";

    private View root;
    private ImageView iconButton;
    private TextView previewName;
    private TextView previewScope;
    private TextInputLayout nameLayout;
    private TextInputEditText nameInput;
    private MaterialButtonToggleGroup scopeGroup;
    private Chip automaticColor;
    private MaterialButton saveButton;
    private MaterialButton mergeButton;
    private MaterialButton deleteButton;

    static CategoryEditSheet newInstance(@Nullable Category category, int usageCount,
                                         ArrayList<String> allNames) {
        CategoryEditSheet sheet = new CategoryEditSheet();
        Bundle args = new Bundle();
        args.putBoolean(ARG_NEW, category == null);
        args.putInt(ARG_USAGE, usageCount);
        args.putStringArrayList(ARG_NAMES, allNames);
        if (category != null) {
            args.putString(ARG_ORIGINAL, category.name);
            args.putLong(ARG_ID, category.id);
            args.putString(ARG_NAME, category.name);
            args.putString(ARG_TYPE, category.typeStr);
            args.putString(ARG_ICON, category.emoji);
            args.putString(ARG_COLOR, category.color);
        }
        sheet.setArguments(args);
        return sheet;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle args = requireArguments();
        isNew = args.getBoolean(ARG_NEW, true);
        categoryId = args.getLong(ARG_ID, 0L);
        originalName = args.getString(ARG_ORIGINAL);
        usageCount = args.getInt(ARG_USAGE, 0);
        uncategorized = SplitSupport.UNCATEGORIZED.equals(originalName);
        List<String> names = args.getStringArrayList(ARG_NAMES);
        if (names != null) categoryNames.addAll(names);

        String storedIcon = args.getString(ARG_ICON, "");
        String initialName = args.getString(ARG_NAME, "");
        selectedIcon = savedInstanceState == null
            ? CategoryVisuals.iconKeyFor(storedIcon, initialName)
            : savedInstanceState.getString(STATE_ICON, CategoryVisuals.DEFAULT_ICON);
        selectedColor = savedInstanceState == null ? args.getString(ARG_COLOR, "")
            : savedInstanceState.getString(STATE_COLOR, "");
        manualIcon = savedInstanceState == null ? !isNew && !storedIcon.trim().isEmpty()
            : savedInstanceState.getBoolean(STATE_MANUAL, false);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_category_edit, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        root = view;
        iconButton = view.findViewById(R.id.buttonCategoryIcon);
        previewName = view.findViewById(R.id.textCategoryPreviewName);
        previewScope = view.findViewById(R.id.textCategoryPreviewScope);
        nameLayout = view.findViewById(R.id.inputEditCategoryName);
        nameInput = view.findViewById(R.id.editCategoryName);
        scopeGroup = view.findViewById(R.id.toggleCategoryScope);
        automaticColor = view.findViewById(R.id.chipCategoryColorAuto);
        saveButton = view.findViewById(R.id.buttonCategorySave);
        mergeButton = view.findViewById(R.id.buttonCategoryMerge);
        deleteButton = view.findViewById(R.id.buttonCategoryDelete);

        ((TextView) view.findViewById(R.id.textCategoryEditTitle)).setText(
            isNew ? R.string.add_category : R.string.category_edit_title);
        String initialName = requireArguments().getString(ARG_NAME, "");
        nameInput.setText(initialName);
        nameInput.setEnabled(!uncategorized);
        nameLayout.setError(null);
        checkInitialScope(requireArguments().getString(ARG_TYPE, Category.TYPE_ALL));
        scopeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) updatePreview();
        });
        nameInput.addTextChangedListener(new NameWatcher());
        iconButton.setOnClickListener(v -> IconPickerSheet.newInstance(
            selectedIcon, selectedColor, typedName())
            .show(getChildFragmentManager(), "icon_picker"));
        automaticColor.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                selectedColor = "";
                renderColorChecks();
                updatePreview();
            }
        });
        buildColorChoices(view.findViewById(R.id.layoutCategoryColors));
        saveButton.setOnClickListener(v -> save());
        mergeButton.setOnClickListener(v -> showTargetDialog(true));
        deleteButton.setOnClickListener(v -> showTargetDialog(false));
        mergeButton.setVisibility(!isNew && !uncategorized ? View.VISIBLE : View.GONE);
        deleteButton.setVisibility(!isNew && !uncategorized ? View.VISIBLE : View.GONE);
        renderColorChecks();
        updatePreview();

        ViewCompat.setOnApplyWindowInsetsListener(view, (target, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            target.setPadding(target.getPaddingLeft(), target.getPaddingTop(),
                target.getPaddingRight(), bars.bottom);
            return windowInsets;
        });
    }

    private void checkInitialScope(String type) {
        if (TransactionType.EXPENSE.name().equals(type)) {
            scopeGroup.check(R.id.buttonCategoryScopeExpense);
        } else if (TransactionType.INCOME.name().equals(type)) {
            scopeGroup.check(R.id.buttonCategoryScopeIncome);
        } else {
            scopeGroup.check(R.id.buttonCategoryScopeBoth);
        }
    }

    private void buildColorChoices(LinearLayout container) {
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (String key : CategoryVisuals.COLOR_KEYS) {
            View choice = inflater.inflate(R.layout.item_category_color, container, false);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(ContextCompat.getColor(requireContext(), CategoryIcon.strongColorRes(key)));
            choice.findViewById(R.id.categoryColorCircle).setBackground(circle);
            ImageView check = choice.findViewById(R.id.categoryColorCheck);
            colorChecks.put(key, check);
            choice.setContentDescription(getString(colorName(key)));
            choice.setOnClickListener(v -> {
                selectedColor = key;
                automaticColor.setChecked(false);
                renderColorChecks();
                updatePreview();
            });
            container.addView(choice);
        }
    }

    private int colorName(String key) {
        switch (key) {
            case "green": return R.string.category_color_green;
            case "teal": return R.string.category_color_teal;
            case "blue": return R.string.category_color_blue;
            case "indigo": return R.string.category_color_indigo;
            case "purple": return R.string.category_color_purple;
            case "pink": return R.string.category_color_pink;
            case "red": return R.string.category_color_red;
            case "orange": return R.string.category_color_orange;
            case "amber": return R.string.category_color_amber;
            case "brown": return R.string.category_color_brown;
            default: return R.string.category_color_gray;
        }
    }

    private void renderColorChecks() {
        automaticColor.setChecked(selectedColor.trim().isEmpty());
        for (Map.Entry<String, ImageView> entry : colorChecks.entrySet()) {
            entry.getValue().setVisibility(entry.getKey().equals(selectedColor)
                ? View.VISIBLE : View.GONE);
        }
    }

    private String typedName() {
        return nameInput.getText() == null ? ""
            : nameInput.getText().toString().trim().replaceAll("\\s+", " ");
    }

    private void updatePreview() {
        if (iconButton == null) return;
        String name = typedName();
        previewName.setText(name.isEmpty() ? getString(R.string.category_name)
            : DisplayLabels.category(requireContext(), name));
        int scope = scopeGroup.getCheckedButtonId();
        previewScope.setText(scope == R.id.buttonCategoryScopeExpense ? R.string.transaction_expense
            : scope == R.id.buttonCategoryScopeIncome ? R.string.transaction_income
            : R.string.category_scope_both);
        CategoryIcon.bindPreview(iconButton, name, selectedIcon, selectedColor);
    }

    private String selectedScope() {
        int checked = scopeGroup.getCheckedButtonId();
        if (checked == R.id.buttonCategoryScopeExpense) return TransactionType.EXPENSE.name();
        if (checked == R.id.buttonCategoryScopeIncome) return TransactionType.INCOME.name();
        return Category.TYPE_ALL;
    }

    @Override
    public void onIconPicked(String iconKey) {
        selectedIcon = iconKey;
        manualIcon = true;
        updatePreview();
    }

    private void save() {
        if (busy) return;
        String name = uncategorized ? originalName : typedName();
        if (name == null || name.isEmpty() || MoneyTransaction.SPLIT_CATEGORY.equals(name)) {
            nameLayout.setError(getString(name == null || name.isEmpty()
                ? R.string.category_name_required : R.string.category_name_invalid));
            return;
        }
        if (isDuplicate(name)) {
            nameLayout.setError(getString(R.string.category_name_duplicate));
            return;
        }
        Category updated = new Category(name);
        updated.id = categoryId;
        updated.typeStr = selectedScope();
        updated.emoji = CategoryVisuals.iconKeyFor(selectedIcon, name);
        updated.color = selectedColor;
        setBusy(true);
        executor.execute(() -> {
            try {
                repository().saveCategory(originalName, updated);
                completeChange();
            } catch (IllegalArgumentException error) {
                showFieldError(R.string.category_name_duplicate);
            } catch (RuntimeException error) {
                showOperationError();
            }
        });
    }

    private boolean isDuplicate(String name) {
        for (String existing : categoryNames) {
            if (originalName != null && existing.equalsIgnoreCase(originalName)) continue;
            if (existing.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private void showTargetDialog(boolean merge) {
        if (busy || originalName == null) return;
        List<String> targets = targetNames();
        if (targets.isEmpty()) {
            Snackbar.make(root, R.string.category_target_required, Snackbar.LENGTH_SHORT).show();
            return;
        }
        View content = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_category_target, null);
        TextView message = content.findViewById(R.id.textCategoryTargetMessage);
        TextInputLayout inputLayout = content.findViewById(R.id.inputCategoryTarget);
        MaterialAutoCompleteTextView input = content.findViewById(R.id.editCategoryTarget);
        List<String> labels = new ArrayList<>();
        for (String target : targets) labels.add(DisplayLabels.category(requireContext(), target));
        input.setAdapter(new NonFilteringArrayAdapter<>(requireContext(),
            android.R.layout.simple_dropdown_item_1line, labels));
        final String[] selected = {null};
        input.setOnItemClickListener((parent, view, position, id) -> {
            selected[0] = targets.get(position);
            inputLayout.setError(null);
        });
        if (merge) {
            message.setVisibility(View.GONE);
        } else {
            selected[0] = SplitSupport.UNCATEGORIZED;
            input.setText(DisplayLabels.category(requireContext(), selected[0]), false);
            message.setText(getResources().getQuantityString(
                R.plurals.category_delete_reassign_message, usageCount, usageCount));
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
            .setTitle(merge ? R.string.category_merge_title : R.string.settings_category_delete_title)
            .setView(content)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(merge ? R.string.action_continue : R.string.action_delete, null)
            .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(v -> {
                if (selected[0] == null) {
                    inputLayout.setError(getString(R.string.category_target_required));
                    return;
                }
                String target = selected[0];
                dialog.dismiss();
                if (merge) confirmMerge(target);
                else deleteInto(target);
            }));
        dialog.show();
    }

    private List<String> targetNames() {
        List<String> targets = new ArrayList<>();
        for (String name : categoryNames) {
            if (!name.equalsIgnoreCase(originalName)) targets.add(name);
        }
        if (!uncategorized && originalName != null
                && !SplitSupport.UNCATEGORIZED.equalsIgnoreCase(originalName)) {
            boolean present = false;
            for (String target : targets) {
                if (SplitSupport.UNCATEGORIZED.equalsIgnoreCase(target)) present = true;
            }
            if (!present) targets.add(0, SplitSupport.UNCATEGORIZED);
        }
        return targets;
    }

    private void confirmMerge(String target) {
        new MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.category_merge_confirmation_title)
            .setMessage(getResources().getQuantityString(
                R.plurals.category_merge_confirmation_message, usageCount,
                usageCount, DisplayLabels.category(requireContext(), originalName),
                DisplayLabels.category(requireContext(), target)))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.category_merge_confirm_action,
                (dialog, which) -> mergeInto(target))
            .show();
    }

    private void mergeInto(String target) {
        if (busy) return;
        setBusy(true);
        executor.execute(() -> {
            try {
                repository().mergeCategories(originalName, target);
                completeChange();
            } catch (RuntimeException error) {
                showOperationError();
            }
        });
    }

    private void deleteInto(String target) {
        if (busy) return;
        setBusy(true);
        executor.execute(() -> {
            try {
                String destination = SplitSupport.UNCATEGORIZED.equals(target) ? null : target;
                repository().deleteCategory(originalName, destination);
                completeChange();
            } catch (RuntimeException error) {
                showOperationError();
            }
        });
    }

    private com.finmana.app.data.TransactionRepository repository() {
        return ((FinManaApplication) requireActivity().getApplication()).getRepository();
    }

    private void completeChange() {
        android.app.Activity activity = getActivity();
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (!isAdded()) return;
            if (getActivity() instanceof Listener) ((Listener) getActivity()).onCategoryChanged();
            dismiss();
        });
    }

    private void showFieldError(int error) {
        android.app.Activity activity = getActivity();
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (!isAdded()) return;
            setBusy(false);
            nameLayout.setError(getString(error));
        });
    }

    private void showOperationError() {
        android.app.Activity activity = getActivity();
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (!isAdded()) return;
            setBusy(false);
            Snackbar.make(root, R.string.category_save_error, Snackbar.LENGTH_SHORT).show();
        });
    }

    private void setBusy(boolean value) {
        busy = value;
        saveButton.setEnabled(!value);
        mergeButton.setEnabled(!value);
        deleteButton.setEnabled(!value);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!(getDialog() instanceof BottomSheetDialog)) return;
        BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_ICON, selectedIcon);
        outState.putString(STATE_COLOR, selectedColor);
        outState.putBoolean(STATE_MANUAL, manualIcon);
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private final class NameWatcher implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        @Override
        public void afterTextChanged(Editable s) {
            nameLayout.setError(null);
            if (!manualIcon) selectedIcon = CategoryVisuals.suggestIcon(s.toString());
            updatePreview();
        }
    }
}
