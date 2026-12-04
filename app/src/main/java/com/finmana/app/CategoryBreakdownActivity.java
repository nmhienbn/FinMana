package com.finmana.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.PeriodRange;
import com.finmana.app.data.TransactionQuery;
import com.finmana.app.data.TransactionType;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Full category report for the exact range selected on the dashboard. */
public class CategoryBreakdownActivity extends AppCompatActivity {
    private static final String EXTRA_START = "category_breakdown_start";
    private static final String EXTRA_END_EXCLUSIVE = "category_breakdown_end_exclusive";
    private static final String EXTRA_LABEL = "category_breakdown_label";
    private static final String EXTRA_HIDE_PROXY = "category_breakdown_hide_proxy";
    private static final String STATE_INCOME = "category_breakdown_income";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<MoneyTransaction> latestTransactions = new ArrayList<>();
    private LinearLayout categoriesContainer;
    private TextView emptyText;
    private TextView totalLabel;
    private TextView totalAmount;
    private long rangeStart;
    private long rangeEndExclusive;
    private boolean hideProxy;
    private boolean showIncome;
    private int loadGeneration;

    @NonNull
    public static Intent createIntent(@NonNull Context context, long startInclusive,
                                      long endExclusive, @NonNull String label,
                                      boolean hideProxy) {
        return new Intent(context, CategoryBreakdownActivity.class)
            .putExtra(EXTRA_START, startInclusive)
            .putExtra(EXTRA_END_EXCLUSIVE, endExclusive)
            .putExtra(EXTRA_LABEL, label)
            .putExtra(EXTRA_HIDE_PROXY, hideProxy);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        setTheme(ThemeHelper.getThemeResId(this));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_category_breakdown);

        Intent intent = getIntent();
        rangeStart = intent.getLongExtra(EXTRA_START, Long.MIN_VALUE);
        rangeEndExclusive = intent.getLongExtra(EXTRA_END_EXCLUSIVE, Long.MAX_VALUE);
        hideProxy = intent.getBooleanExtra(EXTRA_HIDE_PROXY, true);
        showIncome = savedInstanceState != null
            && savedInstanceState.getBoolean(STATE_INCOME, false);

        bindViews(intent.getStringExtra(EXTRA_LABEL));
        MainViewModel viewModel = new ViewModelProvider(this).get(MainViewModel.class);
        viewModel.activeTransactions.observe(this, transactions -> {
            latestTransactions.clear();
            if (transactions != null) latestTransactions.addAll(transactions);
            loadBreakdown();
        });
    }

    private void bindViews(@Nullable String periodLabel) {
        MaterialToolbar toolbar = findViewById(R.id.toolbarCategoryBreakdown);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        ((TextView) findViewById(R.id.textCategoryBreakdownPeriod)).setText(
            periodLabel == null ? getString(R.string.period_all_time) : periodLabel);
        categoriesContainer = findViewById(R.id.layoutCategoryBreakdown);
        emptyText = findViewById(R.id.textCategoryBreakdownEmpty);
        totalLabel = findViewById(R.id.textCategoryBreakdownTotalLabel);
        totalAmount = findViewById(R.id.textCategoryBreakdownTotal);

        MaterialButtonToggleGroup typeToggle = findViewById(R.id.toggleCategoryType);
        typeToggle.check(showIncome ? R.id.buttonCategoryIncome : R.id.buttonCategoryExpense);
        typeToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            showIncome = checkedId == R.id.buttonCategoryIncome;
            loadBreakdown();
        });

        View root = findViewById(R.id.categoryBreakdownRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(view.getPaddingLeft(), bars.top, view.getPaddingRight(),
                Math.max(bars.bottom, ime.bottom));
            return windowInsets;
        });
    }

    private void loadBreakdown() {
        final int generation = ++loadGeneration;
        final List<MoneyTransaction> snapshot = new ArrayList<>(latestTransactions);
        final boolean income = showIncome;
        executor.execute(() -> {
            List<MoneyTransaction> filtered = new ArrayList<>();
            for (MoneyTransaction transaction : snapshot) {
                if (transaction != null && PeriodRange.contains(transaction.occurredAt,
                        rangeStart, rangeEndExclusive)) {
                    filtered.add(transaction);
                }
            }
            Map<String, Long> totals = income
                ? FinanceCalculator.incomeByCategory(filtered, snapshot, hideProxy)
                : FinanceCalculator.expenseByCategory(filtered, hideProxy);
            List<Map.Entry<String, Long>> sorted = new ArrayList<>(totals.entrySet());
            sorted.sort((first, second) -> {
                int byAmount = Long.compare(second.getValue(), first.getValue());
                return byAmount != 0 ? byAmount : first.getKey().compareTo(second.getKey());
            });
            long total = 0;
            for (Map.Entry<String, Long> entry : sorted) total += entry.getValue();
            Breakdown breakdown = new Breakdown(sorted, total);
            runOnUiThread(() -> {
                if (generation != loadGeneration || isFinishing() || isDestroyed()) return;
                render(breakdown, income);
            });
        });
    }

    private void render(Breakdown breakdown, boolean income) {
        totalLabel.setText(income ? R.string.category_breakdown_total_income
            : R.string.category_breakdown_total_expense);
        totalAmount.setText(MoneyFormat.format(breakdown.total));
        emptyText.setText(income ? R.string.category_breakdown_empty_income
            : R.string.category_breakdown_empty_expense);
        emptyText.setVisibility(breakdown.entries.isEmpty() ? View.VISIBLE : View.GONE);
        categoriesContainer.removeAllViews();

        LayoutInflater inflater = LayoutInflater.from(this);
        for (Map.Entry<String, Long> entry : breakdown.entries) {
            View row = inflater.inflate(R.layout.item_category_summary, categoriesContainer, false);
            ((TextView) row.findViewById(R.id.textCatName)).setText(
                DisplayLabels.category(this, entry.getKey()));
            ((TextView) row.findViewById(R.id.textCatAmount)).setText(
                MoneyFormat.format(entry.getValue()));
            int percent = breakdown.total == 0 ? 0
                : (int) (entry.getValue() * 100.0 / breakdown.total);
            TextView percentText = row.findViewById(R.id.textCatPct);
            percentText.setText(getString(R.string.amount_percent, percent));
            int color = CategoryIcon.strongColor(this, entry.getKey());
            percentText.setTextColor(color);
            CategoryIcon.bind(row.findViewById(R.id.catIndicator), entry.getKey());
            LinearProgressIndicator progress = row.findViewById(R.id.progressCategory);
            progress.setIndicatorColor(color);
            progress.setMax(100);
            progress.setProgressCompat(percent, false);
            progress.setVisibility(View.VISIBLE);
            row.setOnClickListener(v -> openTransactions(entry.getKey(), income));
            categoriesContainer.addView(row);
        }
    }

    private void openTransactions(String category, boolean income) {
        TransactionQuery query = TransactionQuery.forEpochRange(rangeStart, rangeEndExclusive,
            ZoneId.systemDefault()).withCategory(category).withType(income
                ? TransactionType.INCOME : TransactionType.EXPENSE);
        FilteredTransactionsSheet.newInstance(query, DisplayLabels.category(this, category))
            .show(getSupportFragmentManager(), "filtered_transactions");
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putBoolean(STATE_INCOME, showIncome);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        loadGeneration++;
        executor.shutdownNow();
        super.onDestroy();
    }

    private static final class Breakdown {
        final List<Map.Entry<String, Long>> entries;
        final long total;

        Breakdown(List<Map.Entry<String, Long>> entries, long total) {
            this.entries = entries;
            this.total = total;
        }
    }
}
