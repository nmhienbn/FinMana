package com.finmana.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AutoCompleteTextView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.finmana.app.data.Budget;
import com.finmana.app.data.Category;
import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.PeriodRange;
import com.finmana.app.data.TransactionQuery;
import com.finmana.app.data.TransactionType;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class BudgetFragment extends Fragment {
    private MainViewModel viewModel;
    private LinearLayout layoutBudgets;
    private View emptyView;
    private View buttonAddBudget;
    private TextView textTotalSpent;
    private TextView textTotalLimit;
    private TextView textTotalPercent;
    private LinearProgressIndicator totalProgress;
    private final List<Category> categories = new ArrayList<>();
    private final List<MoneyTransaction> latestTransactions = new ArrayList<>();
    private List<Budget> latestBudgets = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.activity_settings_budget, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        layoutBudgets = view.findViewById(R.id.layoutBudgets);
        emptyView = view.findViewById(R.id.textNoBudgets);
        textTotalSpent = view.findViewById(R.id.textBudgetTotalSpent);
        textTotalLimit = view.findViewById(R.id.textBudgetTotalLimit);
        textTotalPercent = view.findViewById(R.id.textBudgetTotalPercent);
        totalProgress = view.findViewById(R.id.progressBudgetTotal);
        view.findViewById(R.id.budgetScreenHeader).setVisibility(
            requireActivity() instanceof MainActivity ? View.VISIBLE : View.GONE);
        buttonAddBudget = view.findViewById(R.id.buttonAddBudget);
        buttonAddBudget.setOnClickListener(v -> showBudgetDialog(null));
        view.findViewById(R.id.buttonEmptyBudget).setOnClickListener(v -> showBudgetDialog(null));

        viewModel.categories.observe(getViewLifecycleOwner(), loaded -> {
            categories.clear();
            if (loaded != null) categories.addAll(loaded);
        });
        viewModel.activeTransactions.observe(getViewLifecycleOwner(), transactions -> {
            latestTransactions.clear();
            if (transactions != null) latestTransactions.addAll(transactions);
            renderBudgets(latestBudgets);
        });
        viewModel.budgets.observe(getViewLifecycleOwner(), budgets -> {
            latestBudgets = budgets == null ? new ArrayList<>() : new ArrayList<>(budgets);
            renderBudgets(latestBudgets);
        });
        viewModel.status.observe(getViewLifecycleOwner(), message -> {
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
                viewModel.clearStatus();
            }
        });
    }

    private void renderBudgets(List<Budget> budgets) {
        if (budgets == null || getContext() == null || layoutBudgets == null) return;
        layoutBudgets.removeAllViews();

        ZonedDateTime now = ZonedDateTime.now();
        long from = now.withDayOfMonth(1).toLocalDate().atStartOfDay(now.getZone())
            .toInstant().toEpochMilli();
        long to = now.plusMonths(1).withDayOfMonth(1).toLocalDate().atStartOfDay(now.getZone())
            .toInstant().toEpochMilli();
        List<MoneyTransaction> monthTransactions = new ArrayList<>();
        for (MoneyTransaction transaction : latestTransactions) {
            if (transaction.occurredAt >= from && transaction.occurredAt < to) {
                monthTransactions.add(transaction);
            }
        }
        Map<String, Long> spentByCategory =
            FinanceCalculator.expenseByCategory(monthTransactions, false);

        List<Budget> visibleBudgets = new ArrayList<>();
        long totalSpent = 0;
        long totalLimit = 0;
        for (Budget budget : budgets) {
            if (budget.monthlyLimit <= 0) continue;
            visibleBudgets.add(budget);
            totalSpent += spentByCategory.getOrDefault(budget.category, 0L);
            totalLimit += budget.monthlyLimit;
        }

        int totalPercent = totalLimit == 0 ? 0
            : (int) Math.floor(totalSpent * 100.0 / totalLimit);
        int totalColor = budgetColor(totalSpent, totalLimit, totalProgress);
        textTotalSpent.setText(MoneyFormat.format(totalSpent));
        textTotalLimit.setText(getString(R.string.budget_total_limit, MoneyFormat.format(totalLimit)));
        textTotalPercent.setText(getString(R.string.amount_percent, totalPercent));
        textTotalPercent.setTextColor(totalColor);
        totalProgress.setIndicatorColor(totalColor);
        totalProgress.setProgressCompat(Math.min(100, Math.max(0, totalPercent)), false);

        emptyView.setVisibility(visibleBudgets.isEmpty() ? View.VISIBLE : View.GONE);
        buttonAddBudget.setVisibility(visibleBudgets.isEmpty() ? View.GONE : View.VISIBLE);
        layoutBudgets.setVisibility(visibleBudgets.isEmpty() ? View.GONE : View.VISIBLE);
        for (Budget budget : visibleBudgets) {
            long spent = spentByCategory.getOrDefault(budget.category, 0L);
            int percent = (int) Math.floor(spent * 100.0 / budget.monthlyLimit);
            int color = budgetColor(spent, budget.monthlyLimit, layoutBudgets);
            View item = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_budget_edit, layoutBudgets, false);
            ((TextView) item.findViewById(R.id.textBudgetProgressCategory)).setText(
                DisplayLabels.category(requireContext(), budget.category));
            CategoryIcon.bind(item.findViewById(R.id.textBudgetAvatar), budget.category);
            TextView textPercent = item.findViewById(R.id.textBudgetProgressPercent);
            textPercent.setText(getString(R.string.amount_percent, percent));
            textPercent.setTextColor(color);
            ((TextView) item.findViewById(R.id.textBudgetProgressAmount)).setText(
                getString(R.string.budget_amount_pair, MoneyFormat.format(spent),
                    MoneyFormat.format(budget.monthlyLimit)));
            LinearProgressIndicator progress = item.findViewById(R.id.progressBudget);
            progress.setIndicatorColor(color);
            progress.setProgressCompat(Math.min(100, Math.max(0, percent)), false);
            item.setOnClickListener(v -> {
                TransactionQuery query = TransactionQuery
                    .forPeriod(PeriodRange.Period.MONTH, now.toLocalDate())
                    .withCategory(budget.category).withType(TransactionType.EXPENSE);
                if (requireActivity() instanceof MainActivity) {
                    ((MainActivity) requireActivity()).openTransactions(query);
                } else {
                    startActivity(MainActivity.transactionsIntent(requireContext(), query));
                    requireActivity().finish();
                }
            });
            item.findViewById(R.id.buttonEditBudget).setOnClickListener(v -> showBudgetDialog(budget));
            item.findViewById(R.id.buttonDeleteBudget).setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.budget_delete_title)
                    .setMessage(DisplayLabels.category(requireContext(), budget.category))
                    .setPositiveButton(R.string.action_delete, (dialog, which) ->
                        viewModel.removeBudget(budget.category))
                    .setNegativeButton(R.string.action_cancel, null)
                    .show());
            layoutBudgets.addView(item);
        }
    }

    private int budgetColor(long spent, long limit, View anchor) {
        if (limit > 0 && spent > limit) {
            return ContextCompat.getColor(requireContext(), R.color.expense);
        }
        if (limit > 0 && spent * 5L >= limit * 4L) {
            return ContextCompat.getColor(requireContext(), R.color.warning);
        }
        return MaterialColors.getColor(anchor, com.google.android.material.R.attr.colorPrimary);
    }

    private void showBudgetDialog(Budget existing) {
        if (getContext() == null) return;
        View content = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_budget, null);
        TextInputLayout inputCategory = content.findViewById(R.id.inputBudgetCategory);
        TextInputLayout inputLimit = content.findViewById(R.id.inputBudgetLimit);
        AutoCompleteTextView editCategory = content.findViewById(R.id.editBudgetCategory);
        TextInputEditText editLimit = content.findViewById(R.id.editBudgetLimit);
        List<String> canonicalNames = new ArrayList<>();
        List<String> displayNames = new ArrayList<>();
        for (Category category : categories) {
            if (category.appliesTo(TransactionType.EXPENSE)) {
                canonicalNames.add(category.name);
                displayNames.add(DisplayLabels.category(requireContext(), category.name));
            }
        }
        editCategory.setAdapter(new NonFilteringArrayAdapter<>(requireContext(),
            android.R.layout.simple_dropdown_item_1line, displayNames));
        editCategory.setOnItemClickListener((parent, selectedView, position, id) ->
            editCategory.setTag(canonicalNames.get(position)));
        if (existing != null) {
            editCategory.setTag(existing.category);
            editCategory.setText(DisplayLabels.category(requireContext(), existing.category), false);
            editLimit.setText(String.valueOf(existing.monthlyLimit));
        } else if (!canonicalNames.isEmpty()) {
            editCategory.setTag(canonicalNames.get(0));
            editCategory.setText(displayNames.get(0), false);
        }
        AmountInputFormatter.attach(editLimit);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
            .setTitle(existing == null ? R.string.budget_add_title : R.string.budget_edit_title)
            .setView(content)
            .setPositiveButton(R.string.action_save, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(v -> {
                String typedCategory = editCategory.getText() == null ? ""
                    : editCategory.getText().toString().trim();
                Object selectedTag = editCategory.getTag();
                String selectedCategory = selectedTag instanceof String ? (String) selectedTag : null;
                String category = selectedCategory != null && typedCategory.equals(
                    DisplayLabels.category(requireContext(), selectedCategory))
                    ? selectedCategory : typedCategory;
                long limit = AmountInputFormatter.parse(editLimit.getText() == null
                    ? "" : editLimit.getText().toString());
                inputCategory.setError(category.isEmpty()
                    ? getString(R.string.budget_category_required) : null);
                inputLimit.setError(limit <= 0 ? getString(R.string.budget_limit_required) : null);
                if (category.isEmpty() || limit <= 0) return;
                viewModel.saveBudget(category, limit);
                dialog.dismiss();
            }));
        dialog.show();
    }
}
