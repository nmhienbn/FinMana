package com.finmana.app;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.finmana.app.data.Category;
import com.finmana.app.data.TransactionType;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class AddTransactionActivity extends BaseSettingsActivity {
    private MainViewModel viewModel;
    private final Calendar occurredAt = Calendar.getInstance();
    private final List<Category> categories = new ArrayList<>();
    private TransactionType selectedType = TransactionType.EXPENSE;
    private String selectedCategory;

    private TextInputLayout inputAmount;
    private TextInputEditText editAmount, editNote, editDate, editTime;
    private ChipGroup chipGroupCategories;
    private TextView textCategoryError;
    private MaterialButton buttonExpense, buttonIncome, buttonSave;

    @Override protected int getContentLayoutId() { return R.layout.activity_add_transaction; }
    @Override protected String getToolbarTitle() { return getString(R.string.add_manual_transaction_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);

        inputAmount = findViewById(R.id.inputManualAmount);
        editAmount = findViewById(R.id.editManualAmount);
        editNote = findViewById(R.id.editManualNote);
        editDate = findViewById(R.id.editManualDate);
        editTime = findViewById(R.id.editManualTime);
        chipGroupCategories = findViewById(R.id.chipGroupManualCategories);
        textCategoryError = findViewById(R.id.textManualCategoryError);
        buttonExpense = findViewById(R.id.buttonManualExpense);
        buttonIncome = findViewById(R.id.buttonManualIncome);
        buttonSave = findViewById(R.id.buttonSaveManual);

        AmountInputFormatter.attach(editAmount);
        MaterialButtonToggleGroup typeGroup = findViewById(R.id.toggleManualType);
        typeGroup.check(R.id.buttonManualExpense);
        typeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            selectedType = checkedId == R.id.buttonManualIncome
                ? TransactionType.INCOME : TransactionType.EXPENSE;
            updateTypePresentation();
            updateCategoryOptions();
        });
        updateTypePresentation();

        editDate.setOnClickListener(v -> showDatePicker());
        editTime.setOnClickListener(v -> showTimePicker());
        updateDateTime();
        updateCategoryOptions();
        buttonSave.setOnClickListener(v -> save());

        viewModel.categories.observe(this, loaded -> {
            categories.clear();
            if (loaded != null) categories.addAll(loaded);
            updateCategoryOptions();
        });
    }

       private void updateTypePresentation() {
        int expense = ContextCompat.getColor(this, R.color.color_expense);
        int income = ContextCompat.getColor(this, R.color.color_income);
        int expenseContainer = ContextCompat.getColor(this, R.color.color_expense_bg);
        int incomeContainer = ContextCompat.getColor(this, R.color.color_income_bg);
        int surface = MaterialColors.getColor(buttonExpense,
            com.google.android.material.R.attr.colorSurface);
        int outline = MaterialColors.getColor(buttonExpense,
            com.google.android.material.R.attr.colorOutline);
        int unselectedText = MaterialColors.getColor(buttonExpense,
            com.google.android.material.R.attr.colorOnSurfaceVariant);
        boolean isExpense = selectedType == TransactionType.EXPENSE;

        styleTypeButton(buttonExpense, isExpense, expense, expenseContainer, surface, outline,
            unselectedText);
        styleTypeButton(buttonIncome, !isExpense, income, incomeContainer, surface, outline,
            unselectedText);
        editAmount.setTextColor(isExpense ? MaterialColors.getColor(editAmount,
            com.google.android.material.R.attr.colorOnSurface) : income);
    }

    private void styleTypeButton(MaterialButton button, boolean checked, int semanticColor,
                                 int semanticContainer, int surface, int outline,
                                 int unselectedText) {
        button.setBackgroundTintList(ColorStateList.valueOf(checked ? semanticContainer : surface));
        button.setStrokeColor(ColorStateList.valueOf(checked ? semanticColor : outline));
        button.setTextColor(checked ? semanticColor : unselectedText);
    }

    private void updateCategoryOptions() {
        List<String> names = new ArrayList<>();
        for (Category category : categories) {
            if (selectedType.name().equals(category.typeStr)) names.add(category.name);
        }
        if (selectedCategory == null || !names.contains(selectedCategory)) {
            selectedCategory = selectedType == TransactionType.EXPENSE
                && names.contains("Chưa phân loại") ? "Chưa phân loại"
                : names.isEmpty() ? null : names.get(0);
        }

        chipGroupCategories.removeAllViews();
        int selectedId = View.NO_ID;
        for (String name : names) {
            Chip chip = new Chip(this);
            chip.setId(View.generateViewId());
            chip.setTag(name);
            chip.setText(DisplayLabels.category(this, name));
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            chip.setOnClickListener(v -> {
                selectedCategory = name;
                textCategoryError.setVisibility(View.GONE);
            });
            chipGroupCategories.addView(chip);
            if (name.equals(selectedCategory)) selectedId = chip.getId();
        }
        if (selectedId != View.NO_ID) chipGroupCategories.check(selectedId);
        if (selectedCategory != null) textCategoryError.setVisibility(View.GONE);
    }

    private void showDatePicker() {
        new DatePickerDialog(this, (picker, year, month, day) -> {
            occurredAt.set(Calendar.YEAR, year);
            occurredAt.set(Calendar.MONTH, month);
            occurredAt.set(Calendar.DAY_OF_MONTH, day);
            updateDateTime();
        }, occurredAt.get(Calendar.YEAR), occurredAt.get(Calendar.MONTH),
            occurredAt.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void showTimePicker() {
        new TimePickerDialog(this, (picker, hour, minute) -> {
            occurredAt.set(Calendar.HOUR_OF_DAY, hour);
            occurredAt.set(Calendar.MINUTE, minute);
            occurredAt.set(Calendar.SECOND, 0);
            updateDateTime();
        }, occurredAt.get(Calendar.HOUR_OF_DAY), occurredAt.get(Calendar.MINUTE), true).show();
    }

    private void updateDateTime() {
        editDate.setText(new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
            .format(occurredAt.getTime()));
        editTime.setText(new SimpleDateFormat("HH:mm", Locale.getDefault())
            .format(occurredAt.getTime()));
    }

    private void save() {
        long amount = AmountInputFormatter.parse(editAmount.getText() == null
            ? "" : editAmount.getText().toString());
        String category = selectedCategory == null ? "" : selectedCategory.trim();
        String note = editNote.getText() == null ? "" : editNote.getText().toString();
        inputAmount.setError(amount <= 0 ? getString(R.string.amount_greater_than_zero) : null);
        textCategoryError.setVisibility(category.isEmpty() ? View.VISIBLE : View.GONE);
        if (amount <= 0 || category.isEmpty()) return;

        occurredAt.set(Calendar.SECOND, 0);
        occurredAt.set(Calendar.MILLISECOND, 0);
        buttonSave.setEnabled(false);
        viewModel.addManualTransaction(amount, selectedType, category, note,
            occurredAt.getTimeInMillis(), () -> {
                Toast.makeText(this, R.string.transaction_added, Toast.LENGTH_SHORT).show();
                finish();
            });
    }
}
