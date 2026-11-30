package com.finmana.app;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.finmana.app.data.Budget;
import com.finmana.app.data.ChartPoint;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.TransactionType;
import com.finmana.app.data.v2.DebtEntity;
import com.finmana.app.data.v2.FinanceCalculatorV2;
import com.finmana.app.data.v2.ModelV2Snapshot;
import com.finmana.app.data.v2.PersonEntity;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DashboardFragment extends Fragment {
    private final ExecutorService debtExecutor = Executors.newSingleThreadExecutor();
    private FinManaApplication app;
    private MainViewModel viewModel;
    private int debtLoadGeneration;
    private MaterialButtonToggleGroup periodToggleGroup;
    private ExtendedFloatingActionButton fabAddTransaction;
    private TextView textIncome, textExpense, textNet, textComparison, textPeriodLabel,
        textInternalTransfer;
    private LinearLayout layoutTopCategories;
    private View textNoCategories;
    private View textNoChart;
    private View cardMissingNotes;
    private TextView textMissingNotes;
    private BarChartView chartView;
    private MaterialSwitch switchHideProxy;
    private MaterialButton btnPreviousPeriod, btnNextPeriod;
    private TextView textDebtTotal;
    private TextView textPayableTotal;
    private View textNoDebt;
    private LinearLayout layoutDebtSources;
    private LinearLayout layoutBudgetProgress;
    private View textNoBudgets;
    private List<MoneyTransaction> latestTransactions = new ArrayList<>();
    private List<Budget> latestBudgets = new ArrayList<>();

    private static final String CAT_THU_HO = "Thu hộ";
    private static final String CAT_CHI_HO = "Chi hộ";

    private enum Period { DAY, WEEK, MONTH, QUARTER, YEAR }
    private Period selectedPeriod = Period.MONTH;
    private ZonedDateTime selectedAnchor = ZonedDateTime.now();
    private boolean hideProxy = true;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_dashboard, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        app = (FinManaApplication) requireActivity().getApplication();
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        periodToggleGroup = view.findViewById(R.id.toggleGroupPeriod);
        textIncome = view.findViewById(R.id.textIncome);
        textExpense = view.findViewById(R.id.textExpense);
        textNet = view.findViewById(R.id.textNet);
        textInternalTransfer = view.findViewById(R.id.textInternalTransfer);
        textComparison = view.findViewById(R.id.textComparison);
        textPeriodLabel = view.findViewById(R.id.textPeriodLabel);
        layoutTopCategories = view.findViewById(R.id.layoutTopCategories);
        textNoCategories = view.findViewById(R.id.textNoCategories);
        textNoChart = view.findViewById(R.id.textNoChart);
        cardMissingNotes = view.findViewById(R.id.cardMissingNotes);
        textMissingNotes = view.findViewById(R.id.textMissingNotes);
        chartView = view.findViewById(R.id.barChart);
        fabAddTransaction = view.findViewById(R.id.fabAddTransaction);
        fabAddTransaction.setOnClickListener(v ->
            startActivity(new Intent(requireContext(), AddTransactionActivity.class)));
        androidx.core.widget.NestedScrollView scrollView = view.findViewById(R.id.dashboardScroll);
        scrollView.setOnScrollChangeListener((androidx.core.widget.NestedScrollView v,
                int scrollX, int scrollY, int oldScrollX, int oldScrollY) -> {
            if (scrollY > oldScrollY && scrollY > 24) fabAddTransaction.shrink();
            else if (scrollY < oldScrollY) fabAddTransaction.extend();
        });
        cardMissingNotes.setOnClickListener(v ->
            ((MainActivity) requireActivity()).openUncategorizedTransactions());
        switchHideProxy = view.findViewById(R.id.switchHideProxy);
        btnPreviousPeriod = view.findViewById(R.id.btnPreviousPeriod);
        btnNextPeriod = view.findViewById(R.id.btnNextPeriod);
        textDebtTotal = view.findViewById(R.id.textDebtTotal);
        textPayableTotal = view.findViewById(R.id.textPayableTotal);
        view.findViewById(R.id.cardDebtOverview).setOnClickListener(v ->
            startActivity(new Intent(requireContext(), DebtListActivity.class)));
        textNoDebt = view.findViewById(R.id.textNoDebt);
        layoutDebtSources = view.findViewById(R.id.layoutDebtSources);
        layoutBudgetProgress = view.findViewById(R.id.layoutBudgetProgress);
        textNoBudgets = view.findViewById(R.id.textNoBudgets);
        view.findViewById(R.id.buttonEditBudgets).setOnClickListener(v ->
            startActivity(new Intent(requireContext(), SettingsBudgetActivity.class)));
        setupEmptyStates();

        setupPeriodSelector();
        btnPreviousPeriod.setOnClickListener(v -> movePeriod(-1));
        btnNextPeriod.setOnClickListener(v -> movePeriod(1));
        updatePeriodLabel();

        switchHideProxy.setChecked(hideProxy);
        switchHideProxy.setOnCheckedChangeListener((btn, checked) -> {
            hideProxy = checked;
            refresh(viewModel.activeTransactions.getValue());
        });

        viewModel.activeTransactions.observe(getViewLifecycleOwner(), transactions -> {
            latestTransactions = transactions == null ? new ArrayList<>() : transactions;
            refresh(latestTransactions);
            renderBudgets();
            loadDebtOverview();
        });
        viewModel.budgets.observe(getViewLifecycleOwner(), budgets -> {
            latestBudgets = budgets == null ? new ArrayList<>() : budgets;
            renderBudgets();
        });
    }

    private void setupEmptyStates() {
        View.OnClickListener openTransactions = v ->
            ((MainActivity) requireActivity()).openTransactions();
        configureEmptyState(textNoBudgets, R.drawable.ic_bar_chart,
            getString(R.string.dashboard_no_budgets_title),
            getString(R.string.dashboard_no_budgets_description),
            getString(R.string.dashboard_set_up),
            v -> startActivity(new Intent(requireContext(), SettingsBudgetActivity.class)));
        configureEmptyState(textNoCategories, R.drawable.ic_category,
            getString(R.string.dashboard_no_categories_title),
            getString(R.string.dashboard_no_categories_description),
            getString(R.string.dashboard_view_transactions), openTransactions);
        configureEmptyState(textNoDebt, R.drawable.ic_account,
            getString(R.string.dashboard_no_debt_title),
            getString(R.string.dashboard_no_debt_description),
            getString(R.string.dashboard_view_transactions), openTransactions);
        configureEmptyState(textNoChart, R.drawable.ic_bar_chart,
            getString(R.string.dashboard_no_chart_title),
            getString(R.string.dashboard_no_chart_description),
            getString(R.string.dashboard_view_transactions), openTransactions);
    }

    private void configureEmptyState(View container, int iconRes, String title, String description,
                                     String action, View.OnClickListener listener) {
        ((android.widget.ImageView) container.findViewById(R.id.imageEmptySection))
            .setImageResource(iconRes);
        ((TextView) container.findViewById(R.id.textEmptySectionTitle)).setText(title);
        ((TextView) container.findViewById(R.id.textEmptySectionDescription)).setText(description);
        MaterialButton button = container.findViewById(R.id.buttonEmptySection);
        button.setText(action);
        button.setOnClickListener(listener);
    }

    private void setupPeriodSelector() {
        int[] buttonIds = {R.id.periodDay, R.id.periodWeek, R.id.periodMonth,
            R.id.periodQuarter, R.id.periodYear};
        periodToggleGroup.check(buttonIds[selectedPeriod.ordinal()]);
        periodToggleGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            Period[] periods = Period.values();
            for (int i = 0; i < buttonIds.length; i++) {
                if (buttonIds[i] == checkedId) {
                    selectedPeriod = periods[i];
                    selectedAnchor = ZonedDateTime.now();
                    updatePeriodLabel();
                    refresh(viewModel.activeTransactions.getValue());
                    break;
                }
            }
        });
    }

    private void updatePeriodLabel() {
        ZonedDateTime now = selectedAnchor;
        Locale locale = Locale.getDefault();
        switch (selectedPeriod) {
            case DAY:
                textPeriodLabel.setText(getString(R.string.period_today,
                    now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale))));
                break;
            case WEEK:
                ZonedDateTime start = periodStart(now, Period.WEEK);
                textPeriodLabel.setText(getString(R.string.period_week,
                    start.format(DateTimeFormatter.ofPattern("dd/MM", locale)),
                    start.plusDays(6).format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale))));
                break;
            case MONTH:
                textPeriodLabel.setText(getString(R.string.period_month,
                    now.format(DateTimeFormatter.ofPattern(getString(R.string.period_month_pattern), locale))));
                break;
            case QUARTER:
                textPeriodLabel.setText(getString(R.string.period_quarter,
                    ((now.getMonthValue() - 1) / 3) + 1, now.getYear()));
                break;
            default:
                textPeriodLabel.setText(getString(R.string.period_year, now.getYear()));
        }
        btnNextPeriod.setEnabled(periodStart(selectedAnchor, selectedPeriod)
            .isBefore(periodStart(ZonedDateTime.now(), selectedPeriod)));
    }

    private void movePeriod(int direction) {
        switch (selectedPeriod) {
            case DAY: selectedAnchor = selectedAnchor.plusDays(direction); break;
            case WEEK: selectedAnchor = selectedAnchor.plusWeeks(direction); break;
            case MONTH: selectedAnchor = selectedAnchor.plusMonths(direction); break;
            case QUARTER: selectedAnchor = selectedAnchor.plusMonths(3L * direction); break;
            default: selectedAnchor = selectedAnchor.plusYears(direction); break;
        }
        updatePeriodLabel();
        refresh(viewModel.activeTransactions.getValue());
    }

    private boolean isProxy(MoneyTransaction tx) {
        return CAT_THU_HO.equals(tx.category) || CAT_CHI_HO.equals(tx.category);
    }

    private void refresh(List<MoneyTransaction> all) {
        if (all == null) return;
        List<MoneyTransaction> filtered = currentPeriod(all, selectedPeriod);
        long income = 0, expense = 0, internalTransfer = 0;
        for (MoneyTransaction tx : filtered) {
            if (tx.internalTransfer && tx.type == TransactionType.EXPENSE) {
                internalTransfer += tx.amount;
            }
            if (hideProxy && isProxy(tx)) continue;
            if (tx.type == TransactionType.INCOME) income += FinanceCalculator.incomeForReport(tx);
            else expense += FinanceCalculator.expenseForReport(tx);
        }
        textIncome.setText(getString(R.string.amount_with_sign, "+", MoneyFormat.format(income)));
        textExpense.setText(getString(R.string.amount_with_sign, "−", MoneyFormat.format(expense)));
        textInternalTransfer.setText(MoneyFormat.format(internalTransfer));
        long net = income - expense;
        String netSign = net >= 0 ? "+" : "−";
        textNet.setText(getString(R.string.amount_with_sign, netSign,
            MoneyFormat.format(Math.abs(net))));

        List<MoneyTransaction> prevFiltered = previousPeriod(all, selectedPeriod);
        long prevNet = 0;
        for (MoneyTransaction tx : prevFiltered) {
            if (hideProxy && isProxy(tx)) continue;
            if (tx.type == TransactionType.INCOME) prevNet += FinanceCalculator.incomeForReport(tx);
            else prevNet -= FinanceCalculator.expenseForReport(tx);
        }
        if (prevNet != 0) {
            long diff = net - prevNet;
            double pct = Math.abs((double) diff / prevNet * 100);
            String arrow = diff >= 0 ? "↑" : "↓";
            textComparison.setText(getString(R.string.dashboard_previous_period_comparison, arrow, pct));
            textComparison.setVisibility(View.VISIBLE);
        } else {
            textComparison.setText("");
            textComparison.setVisibility(View.GONE);
        }

        int needsCategory = 0;
        Map<String, List<MoneyTransaction>> splitParts = SplitSupport.partsByParent(filtered);
        for (MoneyTransaction tx : SplitSupport.topLevel(filtered)) {
            List<MoneyTransaction> parts = splitParts.get(tx.syncId);
            if (SplitSupport.needsCategory(tx, parts) || SplitSupport.needsReview(tx, parts)) {
                needsCategory++;
            }
        }
        cardMissingNotes.setVisibility(needsCategory > 0 ? View.VISIBLE : View.GONE);
        textMissingNotes.setText(getResources().getQuantityString(
            R.plurals.missing_notes_count, needsCategory, needsCategory));

        renderTopCategories(filtered);
        List<ChartPoint> points = chartPoints(filtered, selectedPeriod);
        chartView.setPoints(points);
        chartView.setVisibility(points.isEmpty() ? View.GONE : View.VISIBLE);
        textNoChart.setVisibility(points.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void renderTopCategories(List<MoneyTransaction> filtered) {
        layoutTopCategories.removeAllViews();
        Map<String, Long> catTotals = FinanceCalculator.expenseByCategory(filtered, hideProxy);
        long totalExpense = 0;
        for (long amount : catTotals.values()) totalExpense += amount;
        if (catTotals.isEmpty() || totalExpense == 0) {
            textNoCategories.setVisibility(View.VISIBLE);
            return;
        }
        textNoCategories.setVisibility(View.GONE);
        List<Map.Entry<String, Long>> sorted = new ArrayList<>(catTotals.entrySet());
        sorted.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        int count = Math.min(4, sorted.size());
        for (int i = 0; i < count; i++) {
            Map.Entry<String, Long> entry = sorted.get(i);
            long amount = entry.getValue();
            int pct = (int) (amount * 100 / totalExpense);
            View itemView = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_category_summary, layoutTopCategories, false);
            TextView textName = itemView.findViewById(R.id.textCatName);
            TextView textAmount = itemView.findViewById(R.id.textCatAmount);
            TextView textPct = itemView.findViewById(R.id.textCatPct);
            TextView indicator = itemView.findViewById(R.id.catIndicator);
            textName.setText(DisplayLabels.category(requireContext(), entry.getKey()));
            textAmount.setText(MoneyFormat.format(amount));
            textPct.setText(getString(R.string.amount_percent, pct));
            int color = CategoryIcon.strongColor(requireContext(), entry.getKey());
            CategoryIcon.bind(indicator, entry.getKey());
            textPct.setTextColor(color);
            LinearProgressIndicator proportion = itemView.findViewById(R.id.progressCategory);
            proportion.setIndicatorColor(color);
            proportion.setMax(100);
            proportion.setProgressCompat(pct, false);
            proportion.setVisibility(View.VISIBLE);
            layoutTopCategories.addView(itemView);
        }
    }

    private List<MoneyTransaction> currentPeriod(List<MoneyTransaction> items, Period period) {
        ZonedDateTime now = selectedAnchor;
        ZonedDateTime start = periodStart(now, period);
        long startMs = start.toInstant().toEpochMilli();
        long endMs = nextPeriodStart(start, period).toInstant().toEpochMilli();
        List<MoneyTransaction> result = new ArrayList<>();
        for (MoneyTransaction tx : items) {
            if (tx.occurredAt >= startMs && tx.occurredAt < endMs) result.add(tx);
        }
        return result;
    }

    private List<MoneyTransaction> previousPeriod(List<MoneyTransaction> items, Period period) {
        ZonedDateTime now = selectedAnchor;
        ZonedDateTime prevEnd = periodStart(now, period);
        ZonedDateTime prevStart = periodStart(prevEnd.minusSeconds(1), period);
        long startMs = prevStart.toInstant().toEpochMilli();
        long endMs = prevEnd.toInstant().toEpochMilli();
        List<MoneyTransaction> result = new ArrayList<>();
        for (MoneyTransaction tx : items) {
            if (tx.occurredAt >= startMs && tx.occurredAt < endMs) result.add(tx);
        }
        return result;
    }

    private ZonedDateTime periodStart(ZonedDateTime date, Period period) {
        switch (period) {
            case DAY: return date.toLocalDate().atStartOfDay(date.getZone());
            case WEEK: return date.minusDays(date.getDayOfWeek().getValue() - 1).toLocalDate().atStartOfDay(date.getZone());
            case MONTH: return date.withDayOfMonth(1).toLocalDate().atStartOfDay(date.getZone());
            case QUARTER: return date.withMonth(((date.getMonthValue() - 1) / 3) * 3 + 1).withDayOfMonth(1).toLocalDate().atStartOfDay(date.getZone());
            default: return date.withDayOfYear(1).toLocalDate().atStartOfDay(date.getZone());
        }
    }

    private ZonedDateTime nextPeriodStart(ZonedDateTime start, Period period) {
        switch (period) {
            case DAY: return start.plusDays(1);
            case WEEK: return start.plusWeeks(1);
            case MONTH: return start.plusMonths(1);
            case QUARTER: return start.plusMonths(3);
            default: return start.plusYears(1);
        }
    }

    private void renderBudgets() {
        if (layoutBudgetProgress == null || getContext() == null) return;
        layoutBudgetProgress.removeAllViews();
        textNoBudgets.setVisibility(latestBudgets.isEmpty() ? View.VISIBLE : View.GONE);
        if (latestBudgets.isEmpty()) return;

        ZonedDateTime now = ZonedDateTime.now();
        long from = now.withDayOfMonth(1).toLocalDate().atStartOfDay(now.getZone())
            .toInstant().toEpochMilli();
        long to = now.plusMonths(1).withDayOfMonth(1).toLocalDate().atStartOfDay(now.getZone())
            .toInstant().toEpochMilli();
        List<MoneyTransaction> monthTransactions = new ArrayList<>();
        for (MoneyTransaction tx : latestTransactions) {
            if (tx.occurredAt >= from && tx.occurredAt < to) monthTransactions.add(tx);
        }
        Map<String, Long> spentByCategory =
            FinanceCalculator.expenseByCategory(monthTransactions, false);

        int normalColor = com.google.android.material.color.MaterialColors.getColor(
            layoutBudgetProgress, com.google.android.material.R.attr.colorPrimary);
        int warningColor = ContextCompat.getColor(requireContext(), R.color.warning);
        int errorColor = ContextCompat.getColor(requireContext(), R.color.expense);
        for (Budget budget : latestBudgets) {
            if (budget.monthlyLimit <= 0) continue;
            long spent = spentByCategory.getOrDefault(budget.category, 0L);
            int percent = (int) Math.floor(spent * 100.0 / budget.monthlyLimit);
            int color = spent > budget.monthlyLimit ? errorColor
                : spent * 5L > budget.monthlyLimit * 4L ? warningColor : normalColor;
            View item = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_budget_progress, layoutBudgetProgress, false);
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
            progress.setProgressCompat(Math.min(100, percent), false);
            layoutBudgetProgress.addView(item);
        }
    }

    private void loadDebtOverview() {
        final int generation = ++debtLoadGeneration;
        debtExecutor.execute(() -> {
            try {
                ModelV2Snapshot snapshot = app.getRepository().loadModelV2();
                FinanceCalculatorV2 calculator = app.getRepository().modelV2Calculator(snapshot);
                Map<String, PersonEntity> peopleById = new HashMap<>();
                for (PersonEntity person : snapshot.people) {
                    if (person != null) peopleById.put(person.syncId, person);
                }
                Map<String, Long> remainingByPerson = new java.util.LinkedHashMap<>();
                for (DebtEntity debt : snapshot.debts) {
                    if (debt == null || debt.deleted
                            || !DebtEntity.DIRECTION_THEY_OWE.equals(debt.direction)) continue;
                    long remaining = calculator.remaining(debt.syncId);
                    if (remaining > 0) {
                        remainingByPerson.merge(debt.personSyncId, remaining, Long::sum);
                    }
                }
                List<DebtPersonTotal> people = new ArrayList<>();
                for (Map.Entry<String, Long> entry : remainingByPerson.entrySet()) {
                    PersonEntity person = peopleById.get(entry.getKey());
                    String name = person == null || person.displayName == null
                        || person.displayName.trim().isEmpty()
                        ? getString(R.string.debt_unknown_party) : person.displayName.trim();
                    people.add(new DebtPersonTotal(name, entry.getValue()));
                }
                people.sort((a, b) -> Long.compare(b.amount, a.amount));
                DebtOverview overview = new DebtOverview(calculator.totalReceivableRemaining(),
                    calculator.totalPayableRemaining(),
                    new ArrayList<>(people.subList(0, Math.min(3, people.size()))));
                android.app.Activity activity = getActivity();
                if (activity == null) return;
                activity.runOnUiThread(() -> {
                    if (generation != debtLoadGeneration || !isAdded() || getView() == null) return;
                    renderDebtOverview(overview);
                });
            } catch (RuntimeException error) {
                android.util.Log.w("FinMana-Dashboard", "Unable to load debt model v2", error);
            }
        });
    }

    private void renderDebtOverview(DebtOverview overview) {
        layoutDebtSources.removeAllViews();
        for (DebtPersonTotal person : overview.people) {
            View item = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_category_summary, layoutDebtSources, false);
            ((TextView) item.findViewById(R.id.textCatName)).setText(person.displayName);
            ((TextView) item.findViewById(R.id.textCatAmount)).setText(MoneyFormat.format(person.amount));
            TextView debtLabel = item.findViewById(R.id.textCatPct);
            debtLabel.setText(R.string.debt_remaining);
            int debtColor = ContextCompat.getColor(requireContext(), R.color.transfer);
            debtLabel.setTextColor(debtColor);
            android.graphics.drawable.GradientDrawable debtIndicator =
                new android.graphics.drawable.GradientDrawable();
            debtIndicator.setColor(debtColor);
            debtIndicator.setCornerRadius(999f);
            TextView debtAvatar = item.findViewById(R.id.catIndicator);
            debtAvatar.setBackground(debtIndicator);
            debtAvatar.setCompoundDrawablesRelativeWithIntrinsicBounds(
                R.drawable.ic_account, 0, 0, 0);
            TextViewCompat.setCompoundDrawableTintList(debtAvatar, ColorStateList.valueOf(
                MaterialColors.getColor(debtAvatar,
                    com.google.android.material.R.attr.colorSurface)));
            item.findViewById(R.id.progressCategory).setVisibility(View.GONE);
            layoutDebtSources.addView(item);
        }
        textDebtTotal.setText(MoneyFormat.format(overview.receivableTotal));
        textPayableTotal.setText(MoneyFormat.format(overview.payableTotal));
        textNoDebt.setVisibility(overview.receivableTotal == 0 && overview.payableTotal == 0
            ? View.VISIBLE : View.GONE);
    }

    private static final class DebtPersonTotal {
        final String displayName;
        final long amount;

        DebtPersonTotal(String displayName, long amount) {
            this.displayName = displayName;
            this.amount = amount;
        }
    }

    private static final class DebtOverview {
        final long receivableTotal;
        final long payableTotal;
        final List<DebtPersonTotal> people;

        DebtOverview(long receivableTotal, long payableTotal, List<DebtPersonTotal> people) {
            this.receivableTotal = receivableTotal;
            this.payableTotal = payableTotal;
            this.people = people;
        }
    }

    private List<ChartPoint> chartPoints(List<MoneyTransaction> items, Period period) {
        ZoneId zone = ZoneId.systemDefault();
        DateTimeFormatter keyFmt;
        switch (period) {
            case DAY: keyFmt = DateTimeFormatter.ofPattern("HH'h'"); break;
            case WEEK:
            case MONTH: keyFmt = DateTimeFormatter.ofPattern("dd/MM"); break;
            default: keyFmt = DateTimeFormatter.ofPattern("MM/yy"); break;
        }
        java.util.TreeMap<ZonedDateTime, List<MoneyTransaction>> grouped = new java.util.TreeMap<>();
        for (MoneyTransaction tx : items) {
            if (hideProxy && isProxy(tx)) continue;
            ZonedDateTime d = Instant.ofEpochMilli(tx.occurredAt).atZone(zone);
            ZonedDateTime key;
            switch (period) {
                case DAY: key = d.truncatedTo(ChronoUnit.HOURS); break;
                case WEEK:
                case MONTH: key = d.toLocalDate().atStartOfDay(zone); break;
                default: key = d.withDayOfMonth(1).toLocalDate().atStartOfDay(zone); break;
            }
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(tx);
        }
        List<ChartPoint> all = new ArrayList<>();
        for (var entry : grouped.entrySet()) {
            long inc = 0, exp = 0;
            for (MoneyTransaction tx : entry.getValue()) {
                if (tx.type == TransactionType.INCOME) inc += FinanceCalculator.incomeForReport(tx);
                else exp += FinanceCalculator.expenseForReport(tx);
            }
            all.add(new ChartPoint(entry.getKey().format(keyFmt), inc, exp));
        }
        int from = Math.max(0, all.size() - 7);
        return all.subList(from, all.size());
    }

    @Override
    public void onDestroyView() {
        debtLoadGeneration++;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        debtExecutor.shutdownNow();
        super.onDestroy();
    }
}
