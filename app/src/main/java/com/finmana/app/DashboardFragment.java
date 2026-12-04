package com.finmana.app;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.finmana.app.data.Budget;
import com.finmana.app.data.ChartPoint;
import com.finmana.app.data.DashboardRange;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.PeriodRange;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.TransactionQuery;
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
import java.time.LocalDate;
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

    private PeriodRange.Period selectedPeriod = PeriodRange.Period.MONTH;
    private LocalDate selectedAnchor = LocalDate.now();
    private LocalDate customStart;
    private LocalDate customEnd;
    private int timeMode = TIME_PERIOD;
    private boolean hideProxy = true;
    private boolean updatingPeriodSelection;

    private static final int TIME_PERIOD = 0;
    private static final int TIME_ALL = 1;
    private static final int TIME_CUSTOM = 2;
    private static final String STATE_PERIOD = "dashboard_period";
    private static final String STATE_ANCHOR = "dashboard_anchor";
    private static final String STATE_TIME_MODE = "dashboard_time_mode";
    private static final String STATE_CUSTOM_START = "dashboard_custom_start";
    private static final String STATE_CUSTOM_END = "dashboard_custom_end";
    private static final String PERIOD_PICKER_REQUEST = "dashboard_period_picker";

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
        restorePeriodState(savedInstanceState);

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
            ((MainActivity) requireActivity()).openUncategorizedTransactions(
                currentTransactionQuery()));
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
        View.OnClickListener openCategoryBreakdown = v -> openCategoryBreakdown();
        view.findViewById(R.id.layoutTopCategoriesHeader)
            .setOnClickListener(openCategoryBreakdown);
        view.findViewById(R.id.buttonViewAllCategories)
            .setOnClickListener(openCategoryBreakdown);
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

    private void restorePeriodState(@Nullable Bundle state) {
        if (state == null) return;
        try {
            selectedPeriod = PeriodRange.Period.valueOf(
                state.getString(STATE_PERIOD, PeriodRange.Period.MONTH.name()));
        } catch (IllegalArgumentException error) {
            selectedPeriod = PeriodRange.Period.MONTH;
        }
        selectedAnchor = LocalDate.ofEpochDay(state.getLong(STATE_ANCHOR,
            LocalDate.now().toEpochDay()));
        timeMode = state.getInt(STATE_TIME_MODE, TIME_PERIOD);
        long savedStart = state.getLong(STATE_CUSTOM_START, Long.MIN_VALUE);
        long savedEnd = state.getLong(STATE_CUSTOM_END, Long.MIN_VALUE);
        if (savedStart != Long.MIN_VALUE && savedEnd != Long.MIN_VALUE) {
            customStart = LocalDate.ofEpochDay(savedStart);
            customEnd = LocalDate.ofEpochDay(savedEnd);
        }
        if (timeMode == TIME_CUSTOM && (customStart == null || customEnd == null
                || customEnd.isBefore(customStart))) {
            timeMode = TIME_PERIOD;
        }
    }

    private void setupPeriodSelector() {
        syncPeriodToggle();
        int[] buttonIds = {R.id.periodDay, R.id.periodWeek, R.id.periodMonth,
            R.id.periodQuarter, R.id.periodYear};
        periodToggleGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (updatingPeriodSelection || !isChecked) return;
            PeriodRange.Period[] periods = PeriodRange.Period.values();
            for (int i = 0; i < buttonIds.length; i++) {
                if (buttonIds[i] == checkedId) {
                    selectedPeriod = periods[i];
                    selectedAnchor = LocalDate.now();
                    timeMode = TIME_PERIOD;
                    updatePeriodLabel();
                    refresh(viewModel.activeTransactions.getValue());
                    break;
                }
            }
        });
        textPeriodLabel.setOnClickListener(v -> showPeriodPicker());
        getChildFragmentManager().setFragmentResultListener(PERIOD_PICKER_REQUEST,
            getViewLifecycleOwner(), (key, result) -> {
                PeriodPickerResult picked = PeriodPickerResult.fromBundle(result);
                if (picked != null) onPeriodPicked(picked);
            });
    }

    private void syncPeriodToggle() {
        int[] buttonIds = {R.id.periodDay, R.id.periodWeek, R.id.periodMonth,
            R.id.periodQuarter, R.id.periodYear};
        updatingPeriodSelection = true;
        try {
            if (timeMode == TIME_PERIOD) periodToggleGroup.check(buttonIds[selectedPeriod.ordinal()]);
            else periodToggleGroup.clearChecked();
        } finally {
            updatingPeriodSelection = false;
        }
    }

    private void showPeriodPicker() {
        String mode = timeMode == TIME_ALL ? PeriodPickerResult.ALL
            : timeMode == TIME_CUSTOM ? PeriodPickerResult.CUSTOM : selectedPeriod.name();
        LocalDate anchor = timeMode == TIME_CUSTOM && customStart != null
            ? customStart : selectedAnchor;
        PeriodPickerSheet.newInstance(PERIOD_PICKER_REQUEST, mode, anchor,
            customStart, customEnd, true, true)
            .show(getChildFragmentManager(), "dashboard_period_picker");
    }

    private void onPeriodPicked(@NonNull PeriodPickerResult picked) {
        if (PeriodPickerResult.ALL.equals(picked.mode)) {
            timeMode = TIME_ALL;
        } else if (PeriodPickerResult.CUSTOM.equals(picked.mode)) {
            if (picked.start == null || picked.end == null || picked.end.isBefore(picked.start)) {
                return;
            }
            customStart = picked.start;
            customEnd = picked.end;
            timeMode = TIME_CUSTOM;
        } else {
            if (picked.start == null) return;
            try {
                selectedPeriod = PeriodRange.Period.valueOf(picked.mode);
            } catch (IllegalArgumentException error) {
                return;
            }
            selectedAnchor = picked.start;
            timeMode = TIME_PERIOD;
        }
        syncPeriodToggle();
        updatePeriodLabel();
        refresh(viewModel.activeTransactions.getValue());
    }

    private void updatePeriodLabel() {
        LocalDate now = selectedAnchor;
        Locale locale = Locale.getDefault();
        if (timeMode == TIME_ALL) {
            textPeriodLabel.setText(R.string.period_all_time);
        } else if (timeMode == TIME_CUSTOM) {
            textPeriodLabel.setText(getString(R.string.period_label_custom_range,
                customStart.format(DateTimeFormatter.ofPattern("dd/MM", locale)),
                customEnd.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale))));
        } else {
            switch (selectedPeriod) {
                case DAY:
                    textPeriodLabel.setText(now.equals(LocalDate.now())
                        ? getString(R.string.period_label_today)
                        : now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale)));
                    break;
                case WEEK:
                    LocalDate start = now.minusDays(now.getDayOfWeek().getValue() - 1L);
                    textPeriodLabel.setText(getString(R.string.period_label_week,
                        start.format(DateTimeFormatter.ofPattern("dd/MM", locale)),
                        start.plusDays(6).format(DateTimeFormatter.ofPattern("dd/MM", locale))));
                    break;
                case MONTH:
                    textPeriodLabel.setText(getString(R.string.period_label_month,
                        now.getMonthValue(), now.getYear()));
                    break;
                case QUARTER:
                    textPeriodLabel.setText(getString(R.string.period_label_quarter,
                        ((now.getMonthValue() - 1) / 3) + 1, now.getYear()));
                    break;
                default:
                    textPeriodLabel.setText(getString(R.string.period_label_year, now.getYear()));
            }
        }
        textPeriodLabel.setContentDescription(getString(R.string.period_open_picker,
            textPeriodLabel.getText()));
        boolean canNavigate = timeMode == TIME_PERIOD;
        btnPreviousPeriod.setEnabled(canNavigate);
        btnNextPeriod.setEnabled(canNavigate && PeriodRange.start(selectedPeriod, selectedAnchor,
            ZoneId.systemDefault()) < PeriodRange.start(selectedPeriod, LocalDate.now(),
            ZoneId.systemDefault()));
    }

    private void movePeriod(int direction) {
        if (timeMode != TIME_PERIOD) return;
        selectedAnchor = PeriodRange.move(selectedAnchor, selectedPeriod, direction);
        updatePeriodLabel();
        refresh(viewModel.activeTransactions.getValue());
    }

    private long[] currentTimeRange() {
        ZoneId zone = ZoneId.systemDefault();
        if (timeMode == TIME_CUSTOM) {
            DashboardRange range = DashboardRange.inclusive(customStart, customEnd);
            return new long[]{range.startMillis(zone), range.endExclusiveMillis(zone)};
        }
        if (timeMode == TIME_PERIOD) {
            return new long[]{PeriodRange.start(selectedPeriod, selectedAnchor, zone),
                PeriodRange.end(selectedPeriod, selectedAnchor, zone)};
        }
        return new long[]{Long.MIN_VALUE, Long.MAX_VALUE};
    }

    private void openCategoryBreakdown() {
        long[] range = currentTimeRange();
        startActivity(CategoryBreakdownActivity.createIntent(requireContext(), range[0], range[1],
            textPeriodLabel.getText().toString(), hideProxy));
    }

    private TransactionQuery currentTransactionQuery() {
        if (timeMode == TIME_ALL) return TransactionQuery.allTime();
        if (timeMode == TIME_CUSTOM && customStart != null && customEnd != null) {
            return TransactionQuery.forCustomRange(customStart, customEnd);
        }
        return TransactionQuery.forPeriod(selectedPeriod, selectedAnchor);
    }

    private boolean isProxy(MoneyTransaction tx) {
        return CAT_THU_HO.equals(tx.category) || CAT_CHI_HO.equals(tx.category);
    }

    private void refresh(List<MoneyTransaction> all) {
        if (all == null) return;
        List<MoneyTransaction> filtered = currentPeriod(all);
        long income = 0, expense = 0, internalTransfer = 0;
        for (MoneyTransaction tx : filtered) {
            if (tx.internalTransfer && tx.type == TransactionType.EXPENSE) {
                internalTransfer += tx.amount;
            }
            if (hideProxy && isProxy(tx)) continue;
            if (tx.type == TransactionType.INCOME) income += FinanceCalculator.incomeForReport(tx, all);
            else expense += FinanceCalculator.expenseForReport(tx);
        }
        textIncome.setText(getString(R.string.amount_with_sign, "+", MoneyFormat.format(income)));
        textExpense.setText(getString(R.string.amount_with_sign, "−", MoneyFormat.format(expense)));
        textInternalTransfer.setText(MoneyFormat.format(internalTransfer));
        long net = income - expense;
        String netSign = net >= 0 ? "+" : "−";
        textNet.setText(getString(R.string.amount_with_sign, netSign,
            MoneyFormat.format(Math.abs(net))));

        List<MoneyTransaction> prevFiltered = previousPeriod(all);
        long prevNet = 0;
        for (MoneyTransaction tx : prevFiltered) {
            if (hideProxy && isProxy(tx)) continue;
            if (tx.type == TransactionType.INCOME) {
                prevNet += FinanceCalculator.incomeForReport(tx, all);
            }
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
        List<ChartPoint> points = chartPoints(filtered, all);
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
            ImageView indicator = itemView.findViewById(R.id.catIndicator);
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
            itemView.setOnClickListener(v -> {
                TransactionQuery query = currentTransactionQuery()
                    .withCategory(entry.getKey())
                    .withType(TransactionType.EXPENSE);
                FilteredTransactionsSheet.newInstance(query,
                    DisplayLabels.category(requireContext(), entry.getKey()))
                    .show(getChildFragmentManager(), "filtered_transactions");
            });
            layoutTopCategories.addView(itemView);
        }
    }

    private List<MoneyTransaction> currentPeriod(List<MoneyTransaction> items) {
        long[] range = currentTimeRange();
        long startMs = range[0];
        long endMs = range[1];
        List<MoneyTransaction> result = new ArrayList<>();
        for (MoneyTransaction tx : items) {
            if (PeriodRange.contains(tx.occurredAt, startMs, endMs)) result.add(tx);
        }
        return result;
    }

    private List<MoneyTransaction> previousPeriod(List<MoneyTransaction> items) {
        if (timeMode == TIME_ALL) return new ArrayList<>();
        ZoneId zone = ZoneId.systemDefault();
        long startMs;
        long endMs;
        if (timeMode == TIME_CUSTOM) {
            DashboardRange previous = DashboardRange.inclusive(customStart, customEnd).previous();
            startMs = previous.startMillis(zone);
            endMs = previous.endExclusiveMillis(zone);
        } else {
            LocalDate previousAnchor = PeriodRange.move(selectedAnchor, selectedPeriod, -1);
            startMs = PeriodRange.start(selectedPeriod, previousAnchor, zone);
            endMs = PeriodRange.end(selectedPeriod, previousAnchor, zone);
        }
        List<MoneyTransaction> result = new ArrayList<>();
        for (MoneyTransaction tx : items) {
            if (PeriodRange.contains(tx.occurredAt, startMs, endMs)) result.add(tx);
        }
        return result;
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
            ImageView debtAvatar = item.findViewById(R.id.catIndicator);
            debtAvatar.setBackground(debtIndicator);
            debtAvatar.setImageResource(R.drawable.ic_account);
            debtAvatar.setImageTintList(ColorStateList.valueOf(MaterialColors.getColor(debtAvatar,
                com.google.android.material.R.attr.colorSurface)));
            debtAvatar.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int avatarPadding = Math.round(9 * getResources().getDisplayMetrics().density);
            debtAvatar.setPadding(avatarPadding, avatarPadding, avatarPadding, avatarPadding);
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

    private List<ChartPoint> chartPoints(List<MoneyTransaction> items,
                                         List<MoneyTransaction> allTransactions) {
        if (items.isEmpty()) return new ArrayList<>();
        ZoneId zone = ZoneId.systemDefault();
        DashboardRange.Bucket bucket = chartBucket(items, zone);
        DateTimeFormatter keyFmt;
        switch (bucket) {
            case HOUR: keyFmt = DateTimeFormatter.ofPattern("HH'h'"); break;
            case DAY:
            case WEEK: keyFmt = DateTimeFormatter.ofPattern("dd/MM"); break;
            case MONTH: keyFmt = DateTimeFormatter.ofPattern("MM/yy"); break;
            default: keyFmt = DateTimeFormatter.ofPattern("yyyy"); break;
        }
        java.util.TreeMap<ZonedDateTime, List<MoneyTransaction>> grouped = new java.util.TreeMap<>();
        for (MoneyTransaction tx : items) {
            if (hideProxy && isProxy(tx)) continue;
            ZonedDateTime d = Instant.ofEpochMilli(tx.occurredAt).atZone(zone);
            ZonedDateTime key;
            switch (bucket) {
                case HOUR: key = d.truncatedTo(ChronoUnit.HOURS); break;
                case DAY: key = d.toLocalDate().atStartOfDay(zone); break;
                case WEEK:
                    LocalDate date = d.toLocalDate();
                    key = date.minusDays(date.getDayOfWeek().getValue() - 1L).atStartOfDay(zone);
                    break;
                case MONTH: key = d.withDayOfMonth(1).toLocalDate().atStartOfDay(zone); break;
                default: key = d.withDayOfYear(1).toLocalDate().atStartOfDay(zone); break;
            }
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(tx);
        }
        List<ChartPoint> all = new ArrayList<>();
        for (var entry : grouped.entrySet()) {
            long inc = 0, exp = 0;
            for (MoneyTransaction tx : entry.getValue()) {
                if (tx.type == TransactionType.INCOME) {
                    inc += FinanceCalculator.incomeForReport(tx, allTransactions);
                }
                else exp += FinanceCalculator.expenseForReport(tx);
            }
            all.add(new ChartPoint(entry.getKey().format(keyFmt), inc, exp));
        }
        int from = Math.max(0, all.size() - 7);
        return all.subList(from, all.size());
    }

    private DashboardRange.Bucket chartBucket(List<MoneyTransaction> items, ZoneId zone) {
        if (timeMode == TIME_CUSTOM) {
            return DashboardRange.inclusive(customStart, customEnd).customBucket();
        }
        if (timeMode == TIME_ALL) {
            LocalDate first = null;
            LocalDate last = null;
            for (MoneyTransaction tx : items) {
                LocalDate date = Instant.ofEpochMilli(tx.occurredAt).atZone(zone).toLocalDate();
                if (first == null || date.isBefore(first)) first = date;
                if (last == null || date.isAfter(last)) last = date;
            }
            return DashboardRange.inclusive(first, last).allTimeBucket();
        }
        switch (selectedPeriod) {
            case DAY: return DashboardRange.Bucket.HOUR;
            case WEEK:
            case MONTH: return DashboardRange.Bucket.DAY;
            default: return DashboardRange.Bucket.MONTH;
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putString(STATE_PERIOD, selectedPeriod.name());
        outState.putLong(STATE_ANCHOR, selectedAnchor.toEpochDay());
        outState.putInt(STATE_TIME_MODE, timeMode);
        if (customStart != null) outState.putLong(STATE_CUSTOM_START, customStart.toEpochDay());
        if (customEnd != null) outState.putLong(STATE_CUSTOM_END, customEnd.toEpochDay());
        super.onSaveInstanceState(outState);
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
