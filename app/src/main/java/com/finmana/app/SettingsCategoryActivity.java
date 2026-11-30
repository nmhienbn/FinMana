package com.finmana.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.Toast;

import androidx.lifecycle.ViewModelProvider;

import com.finmana.app.data.Category;
import com.finmana.app.data.TransactionType;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.util.Arrays;
import java.util.List;

public class SettingsCategoryActivity extends BaseSettingsActivity {
    private MainViewModel viewModel;
    private ChipGroup chipGroupIncome, chipGroupExpense;

    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_category; }
    @Override
    protected String getToolbarTitle() { return getString(R.string.settings_category_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);

        chipGroupIncome = findViewById(R.id.chipGroupIncome);
        chipGroupExpense = findViewById(R.id.chipGroupExpense);

        Button btnAddCategory = findViewById(R.id.btnAddCategory);
        btnAddCategory.setOnClickListener(v -> showAddCategoryDialog());

        viewModel.categories.observe(this, this::renderCategories);

        viewModel.status.observe(this, msg -> {
            if (msg != null) {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                viewModel.clearStatus();
            }
        });
    }

    private void renderCategories(List<Category> categories) {
        if (categories == null) return;
        chipGroupIncome.removeAllViews();
        chipGroupExpense.removeAllViews();
        for (Category cat : categories) {
            String displayName = DisplayLabels.category(this, cat.name);
            Chip chip = new Chip(this);
            chip.setText(displayName);
            chip.setCloseIconVisible(true);
            chip.setCloseIconContentDescription(
                getString(R.string.settings_category_delete_description, displayName));
            chip.setOnCloseIconClickListener(v ->
                new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.settings_category_delete_title)
                    .setMessage(getString(R.string.settings_category_delete_message, displayName))
                    .setPositiveButton(R.string.action_delete,
                        (d, w) -> viewModel.removeCategory(cat.name, cat.getType()))
                    .setNegativeButton(R.string.action_cancel, null)
                    .show());
            if (cat.typeStr.equals(TransactionType.INCOME.name())) {
                chipGroupIncome.addView(chip);
            } else {
                chipGroupExpense.addView(chip);
            }
        }
    }

    private void showAddCategoryDialog() {
        View dialogView = LayoutInflater.from(this)
            .inflate(R.layout.dialog_add_category, null);
        TextInputEditText editName = dialogView.findViewById(R.id.editCategoryName);
        AutoCompleteTextView spinnerType = dialogView.findViewById(R.id.spinnerCategoryType);

        String[] typeLabels = {
            getString(R.string.transaction_income), getString(R.string.transaction_expense)
        };
        NonFilteringArrayAdapter<String> typeAdapter = new NonFilteringArrayAdapter<>(this,
            android.R.layout.simple_dropdown_item_1line, Arrays.asList(typeLabels));
        spinnerType.setAdapter(typeAdapter);
        spinnerType.setText(typeLabels[1], false);

        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.add_category)
            .setView(dialogView)
            .setPositiveButton(R.string.action_add, (d, w) -> {
                String name = editName.getText() != null ? editName.getText().toString().trim() : "";
                String typeLabel = spinnerType.getText().toString();
                if (name.isEmpty()) return;
                TransactionType type = typeLabel.equals(typeLabels[0])
                    ? TransactionType.INCOME : TransactionType.EXPENSE;
                viewModel.addCategory(name, type);
            })
            .setNegativeButton(R.string.action_cancel, null)
            .show();
    }
}
