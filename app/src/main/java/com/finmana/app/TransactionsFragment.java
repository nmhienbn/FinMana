package com.finmana.app;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.core.util.Pair;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.finmana.app.data.Category;
import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.PeriodRange;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.TransactionSearch;
import com.finmana.app.data.TransactionType;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TransactionsFragment extends Fragment {
    private final ExecutorService filterExecutor = Executors.newSingleThreadExecutor();
    private final Runnable applyFiltersRunnable = this::applyFilters;
    private MainViewModel viewModel;
    private TransactionAdapter adapter;
    private TextInputEditText editSearch;
    private TextInputLayout searchBar;
    private ExtendedFloatingActionButton fabAddTransaction;
    private View emptyView;
    private View periodNavigation;
    private RecyclerView recyclerView;
    private TextView textTransactionCount;
    private TextView textFilterSummary;
    private TextView textPeriodLabel;
    private TextView textEmptyTitle;
    private TextView textEmptyDescription;
    private MaterialButton buttonEmptyAction;
    private MaterialButton btnPreviousPeriod;
    private MaterialButton btnNextPeriod;
    private MaterialButtonToggleGroup periodToggleGroup;
    private ChipGroup chipGroupFilter;
    private Chip chipAll;
    private Chip chipUncategorized;
    private String pendingFilter;
    private PeriodRange.Period pendingPeriod;
    private LocalDate pendingAnchor;
    private List<MoneyTransaction> allTransactions = new ArrayList<>();
    private int filterType = FILTER_ALL;
    private String filterCategoryName;
    private PeriodRange.Period selectedPeriod = PeriodRange.Period.MONTH;
    private LocalDate selectedAnchor = LocalDate.now();
    private LocalDate customStart;
    private LocalDate customEnd;
    private int timeMode = TIME_PERIOD;
    private int filterGeneration;
    private boolean updatingPeriodSelection;

    private static final int FILTER_ALL = 0;
    private static final int FILTER_UNCATEGORIZED = 1;
    private static final int FILTER_NEEDS_REVIEW = 2;
    private static final int TIME_PERIOD = 0;
    private static final int TIME_ALL = 1;
    private static final int TIME_CUSTOM = 2;
    private static final long SEARCH_DEBOUNCE_MS = 200L;
    private static final String STATE_PERIOD = "transactions_period";
    private static final String STATE_ANCHOR = "transactions_anchor";
    private static final String STATE_TIME_MODE = "transactions_time_mode";
    private static final String STATE_CUSTOM_START = "transactions_custom_start";
    private static final String STATE_CUSTOM_END = "transactions_custom_end";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_transactions, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        editSearch = view.findViewById(R.id.editSearch);
        searchBar = view.findViewById(R.id.searchBar);
        emptyView = view.findViewById(R.id.textEmpty);
        recyclerView = view.findViewById(R.id.recyclerTransactions);
        textTransactionCount = view.findViewById(R.id.textTransactionCount);
        textFilterSummary = view.findViewById(R.id.textFilterSummary);
        textPeriodLabel = view.findViewById(R.id.textPeriodLabel);
        periodNavigation = view.findViewById(R.id.periodNavigation);
        periodToggleGroup = view.findViewById(R.id.toggleGroupPeriod);
        btnPreviousPeriod = view.findViewById(R.id.btnPreviousPeriod);
        btnNextPeriod = view.findViewById(R.id.btnNextPeriod);
        textEmptyTitle = view.findViewById(R.id.textEmptyTitle);
        textEmptyDescription = view.findViewById(R.id.textEmptyDescription);
        buttonEmptyAction = view.findViewById(R.id.buttonEmptyAction);
        chipGroupFilter = view.findViewById(R.id.chipGroupFilter);
        fabAddTransaction = view.findViewById(R.id.fabAddTransaction);
        fabAddTransaction.setOnClickListener(v -> openManualEntry());
        view.findViewById(R.id.buttonSearchTransaction).setOnClickListener(v -> toggleSearch(view));
        view.findViewById(R.id.buttonTransactionMenu).setOnClickListener(this::showOverflowMenu);
        buttonEmptyAction.setOnClickListener(v -> {
            if (allTransactions.isEmpty()) openManualEntry();
            else clearFilters();
        });

        restorePeriodState(savedInstanceState);
        setupPeriodSelector(view);
        setupFilterChips();
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new TransactionAdapter(tx -> EditTransactionBottomSheet.newInstance(tx)
            .show(getChildFragmentManager(), "edit_transaction"), part -> {
                Intent intent = new Intent(requireContext(), SplitTransactionActivity.class)
                    .putExtra(SplitTransactionActivity.EXTRA_TRANSACTION_ID, part.id);
                MoneyTransaction parent = null;
                for (MoneyTransaction tx : allTransactions) {
                    if (tx.syncId.equals(part.parentSyncId)) {
                        parent = tx;
                        break;
                    }
                }
                if (parent != null) {
                    intent.putExtra(SplitTransactionActivity.EXTRA_TRANSACTION_ID, parent.id)
                        .putExtra(SplitTransactionActivity.EXTRA_PART_SYNC_ID, part.syncId);
                    startActivity(intent);
                }
            }, this::applyFilters);
        recyclerView.setAdapter(adapter);
        recyclerView.addItemDecoration(new GroupedCardDecoration(recyclerView));
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recycler, int dx, int dy) {
                if (dy > 6) fabAddTransaction.shrink();
                else if (dy < -6) fabAddTransaction.extend();
            }
        });
        attachSwipeDelete(view);

        editSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                editSearch.removeCallbacks(applyFiltersRunnable);
                editSearch.postDelayed(applyFiltersRunnable, SEARCH_DEBOUNCE_MS);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        viewModel.activeTransactions.observe(getViewLifecycleOwner(), list -> {
            if (list != null) {
                allTransactions = new ArrayList<>(list);
                applyFilters();
            }
        });
        if ("missing_note".equals(pendingFilter) || "uncategorized".equals(pendingFilter)) {
            showUncategorizedFilter(pendingPeriod, pendingAnchor);
        }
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
        if (timeMode == TIME_CUSTOM && (customStart == null || customEnd == null)) {
            timeMode = TIME_PERIOD;
        }
    }

    private int[] periodButtonIds() {
        return new int[]{R.id.periodAll, R.id.periodDay, R.id.periodWeek, R.id.periodMonth,
            R.id.periodQuarter, R.id.periodYear, R.id.periodCustom};
    }

    private void setupPeriodSelector(View view) {
        checkCurrentPeriodButton();
        periodToggleGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (updatingPeriodSelection || !isChecked) return;
            if (checkedId == R.id.periodCustom) {
                showCustomRangePicker();
                return;
            }
            if (checkedId == R.id.periodAll) {
                timeMode = TIME_ALL;
            } else {
                int[] buttonIds = periodButtonIds();
                PeriodRange.Period[] periods = PeriodRange.Period.values();
                for (int i = 0; i < periods.length; i++) {
                    if (buttonIds[i + 1] == checkedId) {
                        selectedPeriod = periods[i];
                        selectedAnchor = LocalDate.now();
                        timeMode = TIME_PERIOD;
                        break;
                    }
                }
            }
            updatePeriodLabel();
            applyFilters();
        });
        view.findViewById(R.id.periodCustom).setOnClickListener(v -> {
            if (timeMode == TIME_CUSTOM) showCustomRangePicker();
        });
        btnPreviousPeriod.setOnClickListener(v -> movePeriod(-1));
        btnNextPeriod.setOnClickListener(v -> movePeriod(1));
        updatePeriodLabel();
    }

    private void checkCurrentPeriodButton() {
        int checkedId = timeMode == TIME_ALL ? R.id.periodAll
            : timeMode == TIME_CUSTOM ? R.id.periodCustom
            : periodButtonIds()[selectedPeriod.ordinal() + 1];
        updatingPeriodSelection = true;
        periodToggleGroup.check(checkedId);
        updatingPeriodSelection = false;
    }

    private void updatePeriodLabel() {
        periodNavigation.setVisibility(timeMode == TIME_ALL ? View.GONE : View.VISIBLE);
        if (timeMode == TIME_ALL) return;
        Locale locale = Locale.getDefault();
        if (timeMode == TIME_CUSTOM) {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", locale);
            textPeriodLabel.setText(getString(R.string.transactions_custom_range_label,
                customStart.format(formatter), customEnd.format(formatter)));
            btnNextPeriod.setEnabled(customEnd.isBefore(LocalDate.now()));
            return;
        }
        switch (selectedPeriod) {
            case DAY:
                textPeriodLabel.setText(getString(R.string.period_today,
                    selectedAnchor.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale))));
                break;
            case WEEK:
                LocalDate start = selectedAnchor.minusDays(
                    selectedAnchor.getDayOfWeek().getValue() - 1L);
                textPeriodLabel.setText(getString(R.string.period_week,
                    start.format(DateTimeFormatter.ofPattern("dd/MM", locale)),
                    start.plusDays(6).format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale))));
                break;
            case MONTH:
                textPeriodLabel.setText(getString(R.string.period_month,
                    selectedAnchor.format(DateTimeFormatter.ofPattern(
                        getString(R.string.period_month_pattern), locale))));
                break;
            case QUARTER:
                textPeriodLabel.setText(getString(R.string.period_quarter,
                    ((selectedAnchor.getMonthValue() - 1) / 3) + 1, selectedAnchor.getYear()));
                break;
            default:
                textPeriodLabel.setText(getString(R.string.period_year, selectedAnchor.getYear()));
        }
        btnNextPeriod.setEnabled(PeriodRange.start(selectedPeriod, selectedAnchor,
            ZoneId.systemDefault()) < PeriodRange.start(selectedPeriod, LocalDate.now(),
            ZoneId.systemDefault()));
    }

    private void movePeriod(int direction) {
        if (timeMode == TIME_CUSTOM) {
            long days = customEnd.toEpochDay() - customStart.toEpochDay() + 1L;
            customStart = customStart.plusDays(direction * days);
            customEnd = customEnd.plusDays(direction * days);
        } else if (timeMode == TIME_PERIOD) {
            selectedAnchor = PeriodRange.move(selectedAnchor, selectedPeriod, direction);
        } else {
            return;
        }
        updatePeriodLabel();
        applyFilters();
    }

    private void showCustomRangePicker() {
        LocalDate start = customStart == null ? LocalDate.now().withDayOfMonth(1) : customStart;
        LocalDate end = customEnd == null ? LocalDate.now() : customEnd;
        Pair<Long, Long> initialSelection = new Pair<>(utcMillis(start), utcMillis(end));
        MaterialDatePicker<Pair<Long, Long>> picker = MaterialDatePicker.Builder.dateRangePicker()
            .setTitleText(R.string.transactions_custom_range_title)
            .setSelection(initialSelection)
            .build();
        picker.addOnPositiveButtonClickListener(selection -> {
            if (selection == null || selection.first == null || selection.second == null) return;
            customStart = Instant.ofEpochMilli(selection.first).atZone(ZoneOffset.UTC).toLocalDate();
            customEnd = Instant.ofEpochMilli(selection.second).atZone(ZoneOffset.UTC).toLocalDate();
            if (customEnd.isBefore(customStart)) {
                LocalDate swap = customStart;
                customStart = customEnd;
                customEnd = swap;
            }
            timeMode = TIME_CUSTOM;
            updatePeriodLabel();
            applyFilters();
        });
        picker.addOnDismissListener(dialog -> {
            if (timeMode != TIME_CUSTOM) checkCurrentPeriodButton();
        });
        picker.show(getChildFragmentManager(), "transactions_date_range");
    }

    private static long utcMillis(LocalDate date) {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    private void toggleSearch(View root) {
        boolean show = searchBar.getVisibility() != View.VISIBLE;
        TransitionManager.beginDelayedTransition((ViewGroup) root, new AutoTransition());
        searchBar.setVisibility(show ? View.VISIBLE : View.GONE);
        InputMethodManager keyboard = (InputMethodManager)
            requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (show) {
            editSearch.requestFocus();
            if (keyboard != null) keyboard.showSoftInput(editSearch, InputMethodManager.SHOW_IMPLICIT);
        } else {
            editSearch.setText("");
            editSearch.clearFocus();
            if (keyboard != null) keyboard.hideSoftInputFromWindow(editSearch.getWindowToken(), 0);
        }
    }

    private void openManualEntry() {
        startActivity(new Intent(requireContext(), AddTransactionActivity.class));
    }

    private void showOverflowMenu(View anchor) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.inflate(R.menu.transactions_menu);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_recycle_bin) {
                startActivity(new Intent(requireContext(), RecycleBinActivity.class));
                return true;
            }
            return false;
        });
        menu.show();
    }

    private void attachSwipeDelete(View root) {
        new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(0,
            ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView,
                                  @NonNull RecyclerView.ViewHolder source,
                                  @NonNull RecyclerView.ViewHolder target) {
                return false;
            }

            @Override
            public int getSwipeDirs(@NonNull RecyclerView recyclerView,
                                    @NonNull RecyclerView.ViewHolder viewHolder) {
                int type = adapter.getItemViewType(viewHolder.getBindingAdapterPosition());
                return type == TransactionAdapter.TYPE_HEADER || type == TransactionAdapter.TYPE_PART
                    ? 0 : super.getSwipeDirs(recyclerView, viewHolder);
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                int position = viewHolder.getBindingAdapterPosition();
                MoneyTransaction transaction = adapter.getTransactionAt(position);
                if (transaction == null) {
                    if (position != RecyclerView.NO_POSITION) adapter.notifyItemChanged(position);
                    return;
                }
                viewModel.softDelete(transaction);
                Snackbar.make(root, R.string.transaction_moved_to_recycle_bin, Snackbar.LENGTH_LONG)
                    .setAnchorView(fabAddTransaction)
                    .setAction(R.string.action_undo, v -> viewModel.restore(transaction))
                    .show();
            }

            @Override
            public void onChildDraw(@NonNull Canvas canvas, @NonNull RecyclerView recycler,
                                    @NonNull RecyclerView.ViewHolder viewHolder, float dX, float dY,
                                    int actionState, boolean isCurrentlyActive) {
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE
                        && viewHolder.getItemViewType() == TransactionAdapter.TYPE_TRANSACTION) {
                    drawSwipeBackground(canvas, viewHolder, dX);
                }
                super.onChildDraw(canvas, recycler, viewHolder, dX, dY, actionState, isCurrentlyActive);
            }
        }).attachToRecyclerView(recyclerView);
    }

    private void drawSwipeBackground(Canvas canvas, RecyclerView.ViewHolder viewHolder, float dX) {
        if (dX == 0 || getContext() == null) return;
        View itemView = viewHolder.itemView;
        float density = getResources().getDisplayMetrics().density;
        GradientDrawable background = new GradientDrawable();
        background.setColor(ContextCompat.getColor(requireContext(), R.color.expenseContainer));
        int position = viewHolder.getBindingAdapterPosition();
        float radius = getResources().getDimension(R.dimen.card_corner_radius);
        float top = adapter.isGroupStart(position) ? radius : 0f;
        float bottom = adapter.isGroupEnd(position) ? radius : 0f;
        background.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
        background.setBounds(itemView.getLeft(), itemView.getTop(), itemView.getRight(), itemView.getBottom());
        background.draw(canvas);

        Drawable icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_recycle_bin);
        if (icon == null) return;
        icon = icon.mutate();
        icon.setTint(ContextCompat.getColor(requireContext(), R.color.expense));
        int size = Math.round(24 * density);
        int margin = Math.round(24 * density);
        int centerY = itemView.getTop() + itemView.getHeight() / 2;
        int left = dX > 0 ? itemView.getLeft() + margin
            : itemView.getRight() - margin - size;
        icon.setBounds(left, centerY - size / 2, left + size, centerY + size / 2);
        icon.setAlpha((int) (255 * Math.min(1f, Math.abs(dX) / (72 * density))));
        icon.draw(canvas);
    }

    public void showUncategorizedFilter(PeriodRange.Period period, @Nullable LocalDate anchor) {
        pendingFilter = "uncategorized";
        pendingPeriod = period;
        pendingAnchor = anchor;
        if (getView() == null || periodToggleGroup == null) return;
        if (period == null) {
            timeMode = TIME_ALL;
        } else {
            selectedPeriod = period;
            selectedAnchor = anchor == null ? LocalDate.now() : anchor;
            timeMode = TIME_PERIOD;
        }
        checkCurrentPeriodButton();
        updatePeriodLabel();
        showUncategorizedFilter();
        pendingPeriod = null;
        pendingAnchor = null;
    }

    public void showUncategorizedFilter() {
        pendingFilter = "uncategorized";
        if (getView() == null || chipGroupFilter == null || chipUncategorized == null) return;
        if (editSearch.getText() != null && editSearch.getText().length() > 0) {
            editSearch.setText("");
        }
        selectChip(chipUncategorized);
        filterType = FILTER_UNCATEGORIZED;
        filterCategoryName = null;
        pendingFilter = null;
        if (adapter != null) applyFilters();
    }

    private void selectChip(Chip selected) {
        for (int i = 0; i < chipGroupFilter.getChildCount(); i++) {
            ((Chip) chipGroupFilter.getChildAt(i)).setChecked(chipGroupFilter.getChildAt(i) == selected);
        }
    }

    private void clearFilters() {
        if (editSearch.getText() != null && editSearch.getText().length() > 0) editSearch.setText("");
        selectChip(chipAll);
        filterType = FILTER_ALL;
        filterCategoryName = null;
        timeMode = TIME_ALL;
        checkCurrentPeriodButton();
        updatePeriodLabel();
        applyFilters();
    }

    private void setupFilterChips() {
        chipAll = createFilterChip(getString(R.string.transactions_filter_all), this::clearFilters);
        chipGroupFilter.addView(chipAll);

        chipUncategorized = createFilterChip(
            getString(R.string.category_uncategorized), this::showUncategorizedFilter);
        chipGroupFilter.addView(chipUncategorized);

        Chip chipNeedsReview = createFilterChip(getString(R.string.transactions_filter_needs_review), () -> {
            filterType = FILTER_NEEDS_REVIEW;
            filterCategoryName = null;
            applyFilters();
        });
        chipGroupFilter.addView(chipNeedsReview);

        viewModel.categories.observe(getViewLifecycleOwner(), cats -> {
            if (cats == null) return;
            while (chipGroupFilter.getChildCount() > 3) chipGroupFilter.removeViewAt(3);
            Set<String> actualCategories = new LinkedHashSet<>();
            for (Category category : cats) {
                if (!MoneyTransaction.SPLIT_CATEGORY.equals(category.name)) {
                    actualCategories.add(category.name);
                }
            }
            for (String catName : actualCategories) {
                Chip chip = createFilterChip(catName, () -> {
                    filterCategoryName = catName;
                    filterType = -2;
                    applyFilters();
                });
                chipGroupFilter.addView(chip);
            }
            if (filterType == FILTER_ALL) selectChip(chipAll);
        });
        filterType = FILTER_ALL;
        chipAll.setChecked(true);
    }

    private Chip createFilterChip(String label, Runnable action) {
        Chip chip = new Chip(requireContext());
        chip.setTag(label);
        chip.setText(DisplayLabels.category(requireContext(), label));
        chip.setCheckable(true);
        chip.setOnClickListener(v -> {
            selectChip(chip);
            action.run();
        });
        return chip;
    }

    private long[] currentTimeRange() {
        ZoneId zone = ZoneId.systemDefault();
        if (timeMode == TIME_CUSTOM && customStart != null && customEnd != null) {
            return new long[]{customStart.atStartOfDay(zone).toInstant().toEpochMilli(),
                customEnd.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()};
        }
        if (timeMode == TIME_PERIOD) {
            return new long[]{PeriodRange.start(selectedPeriod, selectedAnchor, zone),
                PeriodRange.end(selectedPeriod, selectedAnchor, zone)};
        }
        return new long[]{Long.MIN_VALUE, Long.MAX_VALUE};
    }

    private void applyFilters() {
        if (adapter == null || editSearch == null) return;
        editSearch.removeCallbacks(applyFiltersRunnable);
        final int generation = ++filterGeneration;
        final List<MoneyTransaction> snapshot = new ArrayList<>(allTransactions);
        final String query = editSearch.getText() == null ? "" : editSearch.getText().toString();
        final int selectedFilter = filterType;
        final String selectedCategory = filterCategoryName;
        final long[] range = currentTimeRange();
        filterExecutor.execute(() -> {
            List<MoneyTransaction> inRange = new ArrayList<>();
            for (MoneyTransaction tx : snapshot) {
                if (tx != null && PeriodRange.contains(tx.occurredAt, range[0], range[1])) {
                    inRange.add(tx);
                }
            }
            Map<String, List<MoneyTransaction>> parts = SplitSupport.partsByParent(inRange);
            List<MoneyTransaction> topLevel = SplitSupport.topLevel(inRange);
            List<MoneyTransaction> result = new ArrayList<>();
            long income = 0;
            long expense = 0;
            for (MoneyTransaction tx : topLevel) {
                List<MoneyTransaction> children = parts.get(tx.syncId);
                if (selectedFilter == FILTER_UNCATEGORIZED
                        && !SplitSupport.needsCategory(tx, children)) continue;
                if (selectedFilter == FILTER_NEEDS_REVIEW
                        && !SplitSupport.needsReview(tx, children)) continue;
                if (selectedFilter == -2
                        && !SplitSupport.matchesCategory(tx, children, selectedCategory)) continue;
                if (!TransactionSearch.matches(tx, children, query)) continue;
                result.add(tx);
                if (tx.type == TransactionType.INCOME) income += FinanceCalculator.incomeForReport(tx);
                else expense += FinanceCalculator.expenseForReport(tx);
                if (children != null) {
                    for (MoneyTransaction child : children) {
                        if (child.type == TransactionType.INCOME) {
                            income += FinanceCalculator.incomeForReport(child);
                        } else {
                            expense += FinanceCalculator.expenseForReport(child);
                        }
                    }
                }
            }
            FilterResult filtered = new FilterResult(result, parts,
                SplitSupport.topLevel(snapshot).size(), income, expense);
            android.app.Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                if (generation != filterGeneration || !isAdded() || getView() == null) return;
                renderFilteredTransactions(filtered);
            });
        });
    }

    private void renderFilteredTransactions(FilterResult filtered) {
        adapter.setItems(filtered.items, filtered.parts);
        int count = filtered.items.size();
        int countResource = count == filtered.totalCount ? R.plurals.transaction_count
            : R.plurals.transaction_count_filtered;
        textTransactionCount.setText(getResources().getQuantityString(countResource, count, count));
        textFilterSummary.setText(getString(R.string.transactions_filter_summary, count,
            MoneyFormat.format(filtered.income), MoneyFormat.format(filtered.expense)));
        boolean empty = filtered.items.isEmpty();
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            boolean noTransactions = filtered.totalCount == 0;
            textEmptyTitle.setText(noTransactions ? R.string.transactions_empty_title
                : R.string.transactions_no_results_title);
            textEmptyDescription.setText(noTransactions
                ? R.string.transactions_empty_description : R.string.transactions_no_results_description);
            buttonEmptyAction.setText(noTransactions ? R.string.transactions_add_transaction
                : R.string.transactions_clear_filters);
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
        filterGeneration++;
        if (editSearch != null) editSearch.removeCallbacks(applyFiltersRunnable);
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        filterExecutor.shutdownNow();
        super.onDestroy();
    }

    private static final class FilterResult {
        final List<MoneyTransaction> items;
        final Map<String, List<MoneyTransaction>> parts;
        final int totalCount;
        final long income;
        final long expense;

        FilterResult(List<MoneyTransaction> items, Map<String, List<MoneyTransaction>> parts,
                     int totalCount, long income, long expense) {
            this.items = items;
            this.parts = parts;
            this.totalCount = totalCount;
            this.income = income;
            this.expense = expense;
        }
    }

    static class TransactionAdapter extends RecyclerView.Adapter<TransactionAdapter.VH> {
        static final int TYPE_HEADER = 0;
        private static final int TYPE_TRANSACTION = 1;
        static final int TYPE_PART = 2;
        private List<Row> rows = new ArrayList<>();
        private Map<String, List<MoneyTransaction>> partsByParent = new LinkedHashMap<>();
        private final Set<String> expandedParents = new LinkedHashSet<>();
        private final OnItemClickListener listener;
        private final OnItemClickListener partListener;
        private final Runnable refreshListener;

        private static class Row {
            LocalDate day;
            long dayNet;
            MoneyTransaction transaction;
            boolean part;
        }

        interface OnItemClickListener {
            void onItemClick(MoneyTransaction tx);
        }

        TransactionAdapter(OnItemClickListener listener, OnItemClickListener partListener,
                           Runnable refreshListener) {
            this.listener = listener;
            this.partListener = partListener;
            this.refreshListener = refreshListener;
        }

        void setItems(List<MoneyTransaction> items, Map<String, List<MoneyTransaction>> parts) {
            this.partsByParent = parts;
            rows = new ArrayList<>();
            Map<LocalDate, List<MoneyTransaction>> grouped = new LinkedHashMap<>();
            for (MoneyTransaction transaction : items) {
                LocalDate day = Instant.ofEpochMilli(transaction.occurredAt)
                    .atZone(ZoneId.systemDefault()).toLocalDate();
                grouped.computeIfAbsent(day, ignored -> new ArrayList<>()).add(transaction);
            }
            for (Map.Entry<LocalDate, List<MoneyTransaction>> entry : grouped.entrySet()) {
                long net = 0;
                for (MoneyTransaction transaction : entry.getValue()) {
                    if (transaction.type == TransactionType.INCOME) {
                        net += FinanceCalculator.incomeForReport(transaction);
                    } else {
                        net -= FinanceCalculator.expenseForReport(transaction);
                    }
                    List<MoneyTransaction> children = partsByParent.get(transaction.syncId);
                    if (children != null) {
                        for (MoneyTransaction part : children) {
                            if (part.type == TransactionType.INCOME) {
                                net += FinanceCalculator.incomeForReport(part);
                            } else {
                                net -= FinanceCalculator.expenseForReport(part);
                            }
                        }
                    }
                }
                Row header = new Row();
                header.day = entry.getKey();
                header.dayNet = net;
                rows.add(header);
                for (MoneyTransaction transaction : entry.getValue()) {
                    Row row = new Row();
                    row.transaction = transaction;
                    rows.add(row);
                    List<MoneyTransaction> children = partsByParent.get(transaction.syncId);
                    if (children != null && expandedParents.contains(transaction.syncId)) {
                        for (MoneyTransaction part : children) {
                            Row child = new Row();
                            child.transaction = part;
                            child.part = true;
                            rows.add(child);
                        }
                    }
                }
            }
            notifyDataSetChanged();
        }

        boolean isGroupStart(int position) {
            return position >= 0 && position < rows.size()
                && (position == 0 || getItemViewType(position - 1) == TYPE_HEADER);
        }

        boolean isGroupEnd(int position) {
            return position >= 0 && position < rows.size()
                && (position == rows.size() - 1 || getItemViewType(position + 1) == TYPE_HEADER);
        }

        private boolean hasDivider(int position) {
            return position >= 0 && position < rows.size() - 1
                && getItemViewType(position) != TYPE_HEADER
                && getItemViewType(position + 1) != TYPE_HEADER;
        }

        MoneyTransaction getTransactionAt(int position) {
            if (position < 0 || position >= rows.size()) return null;
            Row row = rows.get(position);
            return row.part ? null : row.transaction;
        }

        @Override
        public int getItemViewType(int position) {
            if (position < 0 || position >= rows.size()) return TYPE_HEADER;
            Row row = rows.get(position);
            return row.day != null ? TYPE_HEADER : row.part ? TYPE_PART : TYPE_TRANSACTION;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                .inflate(viewType == TYPE_HEADER ? R.layout.item_day_header
                    : viewType == TYPE_PART ? R.layout.item_transaction_part
                    : R.layout.item_transaction, parent, false);
            return new VH(view);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            Row row = rows.get(position);
            if (row.day != null) {
                LocalDate today = LocalDate.now();
                String date = row.day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
                String label = date;
                if (row.day.equals(today)) {
                    label = holder.itemView.getContext().getString(R.string.date_today, date);
                } else if (row.day.equals(today.minusDays(1))) {
                    label = holder.itemView.getContext().getString(R.string.date_yesterday, date);
                }
                holder.textDayHeader.setText(label);
                holder.textDayNet.setText(holder.itemView.getContext().getString(
                    R.string.amount_with_sign, row.dayNet >= 0 ? "+" : "−",
                    MoneyFormat.format(Math.abs(row.dayNet))));
                holder.textDayNet.setTextColor(row.dayNet > 0
                    ? ContextCompat.getColor(holder.itemView.getContext(), R.color.income)
                    : row.dayNet < 0
                    ? ContextCompat.getColor(holder.itemView.getContext(), R.color.expense)
                    : MaterialColors.getColor(holder.textDayNet,
                        com.google.android.material.R.attr.colorOnSurfaceVariant));
                holder.itemView.setOnClickListener(null);
                return;
            }
            MoneyTransaction tx = row.transaction;
            applyGroupShape(holder.itemView, isGroupStart(position), isGroupEnd(position));
            if (row.part) {
                TextView category = holder.itemView.findViewById(R.id.textPartCategory);
                TextView note = holder.itemView.findViewById(R.id.textPartNote);
                TextView amount = holder.itemView.findViewById(R.id.textPartAmount);
                category.setText(DisplayLabels.category(holder.itemView.getContext(), tx.category));
                note.setText(tx.note.trim().isEmpty() ? holder.itemView.getContext().getString(
                    R.string.note_missing) : tx.note.trim());
                boolean income = tx.type == TransactionType.INCOME;
                amount.setText(MoneyFormat.signed(tx.amount, income));
                amount.setTextColor(ContextCompat.getColor(holder.itemView.getContext(),
                    income ? R.color.income : R.color.expense));
                holder.itemView.setOnClickListener(v -> partListener.onItemClick(tx));
                return;
            }
            List<MoneyTransaction> children = partsByParent.get(tx.syncId);
            TransactionRowBinder.bind(holder.itemView, tx, false, children);
            holder.itemView.setOnClickListener(v -> listener.onItemClick(tx));
            View badge = holder.itemView.findViewById(R.id.textPurpose);
            if (tx.isSplitParent()) {
                badge.setClickable(true);
                badge.setFocusable(true);
                badge.setOnClickListener(v -> {
                    if (!expandedParents.add(tx.syncId)) expandedParents.remove(tx.syncId);
                    // Rebuild the flattened rows while keeping the active filters unchanged.
                    refreshListener.run();
                });
            } else {
                badge.setClickable(false);
                badge.setFocusable(false);
                badge.setOnClickListener(null);
            }
        }

        private static void applyGroupShape(View view, boolean start, boolean end) {
            if (!(view instanceof MaterialCardView)) return;
            MaterialCardView card = (MaterialCardView) view;
            float radius = card.getResources().getDimension(R.dimen.card_corner_radius);
            card.setShapeAppearanceModel(card.getShapeAppearanceModel().toBuilder()
                .setTopLeftCornerSize(start ? radius : 0f)
                .setTopRightCornerSize(start ? radius : 0f)
                .setBottomLeftCornerSize(end ? radius : 0f)
                .setBottomRightCornerSize(end ? radius : 0f)
                .build());
            card.setStrokeWidth(0);
        }

        @Override public int getItemCount() { return rows.size(); }

        static class VH extends RecyclerView.ViewHolder {
            TextView textDayHeader;
            TextView textDayNet;

            VH(View view) {
                super(view);
                textDayHeader = view.findViewById(R.id.textDayHeader);
                textDayNet = view.findViewById(R.id.textDayNet);
            }
        }
    }

    private static final class GroupedCardDecoration extends RecyclerView.ItemDecoration {
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;

        GroupedCardDecoration(View anchor) {
            density = anchor.getResources().getDisplayMetrics().density;
            dividerPaint.setColor(MaterialColors.getColor(anchor,
                com.google.android.material.R.attr.colorOutlineVariant));
        }

        @Override
        public void onDrawOver(@NonNull Canvas canvas, @NonNull RecyclerView parent,
                               @NonNull RecyclerView.State state) {
            if (!(parent.getAdapter() instanceof TransactionAdapter)) return;
            TransactionAdapter adapter = (TransactionAdapter) parent.getAdapter();
            float inset = 16 * density;
            float thickness = Math.max(1f, density * 0.5f);
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                int position = parent.getChildAdapterPosition(child);
                if (position == RecyclerView.NO_POSITION || !adapter.hasDivider(position)) continue;
                float bottom = child.getBottom() + child.getTranslationY();
                canvas.drawRect(child.getLeft() + inset, bottom - thickness,
                    child.getRight() - inset, bottom, dividerPaint);
            }
        }
    }
}
