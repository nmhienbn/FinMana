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
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.core.os.BundleCompat;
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
import com.finmana.app.data.TransactionFilter;
import com.finmana.app.data.TransactionQuery;
import com.finmana.app.data.TransactionSearch;
import com.finmana.app.data.TransactionType;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
    private RecyclerView recyclerView;
    private TextView textTransactionCount;
    private TextView textFilterSummary;
    private TextView textPeriodLabel;
    private TextView textEmptyTitle;
    private TextView textEmptyDescription;
    private MaterialButton buttonEmptyAction;
    private ImageButton btnPreviousPeriod;
    private ImageButton btnNextPeriod;
    private View advancedFilterBadge;
    private View layoutActiveFilters;
    private TextView textActiveFilters;
    private ChipGroup chipGroupFilter;
    private Chip chipAll;
    private Chip chipUncategorized;
    private Chip chipNeedsReview;
    private String pendingFilter;
    private TransactionQuery pendingQuery;
    private TransactionFilter.Criteria advancedCriteria = TransactionFilter.Criteria.DEFAULT;
    private List<String> knownCategories = new ArrayList<>();
    private List<MoneyTransaction> allTransactions = new ArrayList<>();
    private int filterType = FILTER_ALL;
    private String filterCategoryName;
    private PeriodRange.Period selectedPeriod = PeriodRange.Period.MONTH;
    private LocalDate selectedAnchor = LocalDate.now();
    private LocalDate customStart;
    private LocalDate customEnd;
    private int timeMode = TIME_PERIOD;
    private int filterGeneration;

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
    private static final String STATE_ADVANCED_CRITERIA = "transactions_advanced_criteria";
    private static final String STATE_QUICK_FILTER = "transactions_quick_filter";
    private static final String STATE_QUICK_CATEGORY = "transactions_quick_category";
    private static final String PERIOD_PICKER_REQUEST = "transactions_period_picker";
    private static final String FILTER_SHEET_REQUEST = "transactions_filter_sheet";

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
        btnPreviousPeriod = view.findViewById(R.id.btnPreviousPeriod);
        btnNextPeriod = view.findViewById(R.id.btnNextPeriod);
        textEmptyTitle = view.findViewById(R.id.textEmptyTitle);
        textEmptyDescription = view.findViewById(R.id.textEmptyDescription);
        buttonEmptyAction = view.findViewById(R.id.buttonEmptyAction);
        chipGroupFilter = view.findViewById(R.id.chipGroupFilter);
        advancedFilterBadge = view.findViewById(R.id.advancedFilterBadge);
        layoutActiveFilters = view.findViewById(R.id.layoutActiveFilters);
        textActiveFilters = view.findViewById(R.id.textActiveFilters);
        fabAddTransaction = view.findViewById(R.id.fabAddTransaction);
        fabAddTransaction.setOnClickListener(v -> openManualEntry());
        view.findViewById(R.id.buttonSearchTransaction).setOnClickListener(v -> toggleSearch(view));
        view.findViewById(R.id.buttonFilterSort).setOnClickListener(v -> showAdvancedFilterSheet());
        view.findViewById(R.id.buttonClearActiveFilters).setOnClickListener(v -> clearAdvancedFilters());
        view.findViewById(R.id.buttonTransactionMenu).setOnClickListener(this::showOverflowMenu);
        buttonEmptyAction.setOnClickListener(v -> {
            if (allTransactions.isEmpty()) openManualEntry();
            else clearFilters();
        });

        restorePeriodState(savedInstanceState);
        setupPeriodSelector(view);
        setupFilterChips();
        getChildFragmentManager().setFragmentResultListener(FILTER_SHEET_REQUEST,
            getViewLifecycleOwner(), (key, result) -> {
                TransactionFilter.Criteria selected = BundleCompat.getSerializable(result,
                    TransactionFilterSheet.RESULT_CRITERIA, TransactionFilter.Criteria.class);
                if (selected == null) return;
                advancedCriteria = selected;
                applyFilters();
            });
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
        updateAdvancedFilterIndicator();
        if ("missing_note".equals(pendingFilter) || "uncategorized".equals(pendingFilter)) {
            if (pendingQuery == null) showUncategorizedFilter();
            else showUncategorizedFilter(pendingQuery);
        } else if (pendingQuery != null) {
            showQuery(pendingQuery);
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
        TransactionFilter.Criteria restoredCriteria = BundleCompat.getSerializable(state,
            STATE_ADVANCED_CRITERIA, TransactionFilter.Criteria.class);
        if (restoredCriteria != null) advancedCriteria = restoredCriteria;
        filterType = state.getInt(STATE_QUICK_FILTER, FILTER_ALL);
        filterCategoryName = state.getString(STATE_QUICK_CATEGORY);
    }

    private void setupPeriodSelector(View view) {
        btnPreviousPeriod.setOnClickListener(v -> movePeriod(-1));
        btnNextPeriod.setOnClickListener(v -> movePeriod(1));
        textPeriodLabel.setOnClickListener(v -> showPeriodPicker());
        getChildFragmentManager().setFragmentResultListener(PERIOD_PICKER_REQUEST,
            getViewLifecycleOwner(), (key, result) -> {
                PeriodPickerResult picked = PeriodPickerResult.fromBundle(result);
                if (picked != null) onPeriodPicked(picked);
            });
        updatePeriodLabel();
    }

    private void showPeriodPicker() {
        String mode = timeMode == TIME_ALL ? PeriodPickerResult.ALL
            : timeMode == TIME_CUSTOM ? PeriodPickerResult.CUSTOM : selectedPeriod.name();
        LocalDate anchor = timeMode == TIME_CUSTOM && customStart != null
            ? customStart : selectedAnchor;
        PeriodPickerSheet.newInstance(PERIOD_PICKER_REQUEST, mode, anchor,
            customStart, customEnd, true, true)
            .show(getChildFragmentManager(), "transactions_period_picker");
    }

    private void onPeriodPicked(@NonNull PeriodPickerResult picked) {
        if (PeriodPickerResult.ALL.equals(picked.mode)) {
            timeMode = TIME_ALL;
        } else if (PeriodPickerResult.CUSTOM.equals(picked.mode)) {
            if (picked.start == null || picked.end == null) return;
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
        updatePeriodLabel();
        applyFilters();
    }

    private void updatePeriodLabel() {
        boolean canNavigate = timeMode == TIME_PERIOD;
        int navigationVisibility = canNavigate ? View.VISIBLE : View.INVISIBLE;
        btnPreviousPeriod.setVisibility(navigationVisibility);
        btnNextPeriod.setVisibility(navigationVisibility);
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
                    textPeriodLabel.setText(selectedAnchor.equals(LocalDate.now())
                        ? getString(R.string.period_label_today)
                        : selectedAnchor.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale)));
                    break;
                case WEEK:
                    LocalDate start = selectedAnchor.minusDays(
                        selectedAnchor.getDayOfWeek().getValue() - 1L);
                    textPeriodLabel.setText(getString(R.string.period_label_week,
                        start.format(DateTimeFormatter.ofPattern("dd/MM", locale)),
                        start.plusDays(6).format(DateTimeFormatter.ofPattern("dd/MM", locale))));
                    break;
                case MONTH:
                    textPeriodLabel.setText(getString(R.string.period_label_month,
                        selectedAnchor.getMonthValue(), selectedAnchor.getYear()));
                    break;
                case QUARTER:
                    textPeriodLabel.setText(getString(R.string.period_label_quarter,
                        ((selectedAnchor.getMonthValue() - 1) / 3) + 1, selectedAnchor.getYear()));
                    break;
                default:
                    textPeriodLabel.setText(getString(R.string.period_label_year,
                        selectedAnchor.getYear()));
            }
        }
        textPeriodLabel.setContentDescription(getString(R.string.period_open_picker,
            textPeriodLabel.getText()));
        btnNextPeriod.setEnabled(canNavigate && PeriodRange.start(selectedPeriod, selectedAnchor,
            ZoneId.systemDefault()) < PeriodRange.start(selectedPeriod, LocalDate.now(),
            ZoneId.systemDefault()));
    }

    private void movePeriod(int direction) {
        if (timeMode != TIME_PERIOD) return;
        selectedAnchor = PeriodRange.move(selectedAnchor, selectedPeriod, direction);
        updatePeriodLabel();
        applyFilters();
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

    private void showAdvancedFilterSheet() {
        TransactionFilterSheet.newInstance(FILTER_SHEET_REQUEST, advancedCriteria,
            availableCategories(), availableSources())
            .show(getChildFragmentManager(), "transactions_filter_sheet");
    }

    private List<String> availableCategories() {
        Set<String> result = new LinkedHashSet<>(knownCategories);
        for (MoneyTransaction transaction : allTransactions) {
            if (transaction == null || transaction.deleted
                    || MoneyTransaction.SPLIT_CATEGORY.equals(transaction.category)) continue;
            String category = transaction.category == null ? "" : transaction.category.trim();
            if (!category.isEmpty()) result.add(category);
        }
        return new ArrayList<>(result);
    }

    private List<String> availableSources() {
        Set<String> result = new LinkedHashSet<>();
        for (MoneyTransaction transaction : allTransactions) {
            if (transaction == null || transaction.deleted || transaction.sourceName == null) continue;
            String source = transaction.sourceName.trim();
            if (!source.isEmpty()) result.add(source);
        }
        return new ArrayList<>(result);
    }

    private void clearAdvancedFilters() {
        advancedCriteria = TransactionFilter.Criteria.DEFAULT;
        applyFilters();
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

    /** Opens an externally supplied period/filter query, replacing earlier advanced filters. */
    public void showQuery(@NonNull TransactionQuery query) {
        pendingQuery = query;
        pendingFilter = null;
        if (getView() == null || textPeriodLabel == null || chipAll == null) return;
        applyQueryPeriod(query);
        if (editSearch.getText() != null && editSearch.getText().length() > 0) {
            editSearch.setText("");
        }
        filterType = FILTER_ALL;
        filterCategoryName = null;
        selectChip(chipAll);
        advancedCriteria = new TransactionFilter.Builder()
            .withType(query.type)
            .withCategories(query.category == null ? null
                : java.util.Collections.singletonList(query.category))
            .withDebtPerson(query.debtPerson)
            .build();
        pendingQuery = null;
        updatePeriodLabel();
        applyFilters();
    }

    /** Opens the same quick filter as the dashboard's missing-notes card, retaining its range. */
    public void showUncategorizedFilter(@NonNull TransactionQuery query) {
        pendingQuery = query;
        pendingFilter = "uncategorized";
        if (getView() == null || textPeriodLabel == null || chipUncategorized == null) return;
        applyQueryPeriod(query);
        advancedCriteria = advancedCriteria.clearFilters();
        updatePeriodLabel();
        showUncategorizedFilter();
    }

    private void applyQueryPeriod(@NonNull TransactionQuery query) {
        if (query.periodMode == TransactionQuery.PeriodMode.PERIOD && query.period != null) {
            selectedPeriod = query.period;
            selectedAnchor = query.anchor == null ? LocalDate.now() : query.anchor;
            timeMode = TIME_PERIOD;
        } else if (query.periodMode == TransactionQuery.PeriodMode.CUSTOM
                && query.customStart != null && query.customEnd != null) {
            customStart = query.customStart;
            customEnd = query.customEnd;
            timeMode = TIME_CUSTOM;
        } else {
            timeMode = TIME_ALL;
        }
    }

    public void showUncategorizedFilter() {
        pendingQuery = null;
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
        advancedCriteria = TransactionFilter.Criteria.DEFAULT;
        timeMode = TIME_ALL;
        updatePeriodLabel();
        applyFilters();
    }

    private void setupFilterChips() {
        chipAll = createFilterChip(getString(R.string.transactions_filter_all), this::clearFilters);
        chipGroupFilter.addView(chipAll);

        chipUncategorized = createFilterChip(
            getString(R.string.category_uncategorized), this::showUncategorizedFilter);
        chipGroupFilter.addView(chipUncategorized);

        chipNeedsReview = createFilterChip(getString(R.string.transactions_filter_needs_review), () -> {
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
            knownCategories = new ArrayList<>(actualCategories);
            for (String catName : actualCategories) {
                Chip chip = createFilterChip(catName, () -> {
                    filterCategoryName = catName;
                    filterType = -2;
                    applyFilters();
                });
                chipGroupFilter.addView(chip);
            }
            syncQuickFilterChip();
        });
        syncQuickFilterChip();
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

    private void syncQuickFilterChip() {
        if (chipAll == null) return;
        Chip selected = chipAll;
        if (filterType == FILTER_UNCATEGORIZED && chipUncategorized != null) {
            selected = chipUncategorized;
        } else if (filterType == FILTER_NEEDS_REVIEW && chipNeedsReview != null) {
            selected = chipNeedsReview;
        } else if (filterType == -2 && filterCategoryName != null) {
            selected = null;
            for (int i = 0; i < chipGroupFilter.getChildCount(); i++) {
                Chip candidate = (Chip) chipGroupFilter.getChildAt(i);
                if (filterCategoryName.equals(candidate.getTag())) {
                    selected = candidate;
                    break;
                }
            }
            if (selected == null) {
                filterType = FILTER_ALL;
                filterCategoryName = null;
                selected = chipAll;
            }
        } else if (filterType != FILTER_ALL && filterType != -2) {
            filterType = FILTER_ALL;
            selected = chipAll;
        }
        selectChip(selected);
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
        final TransactionFilter.Criteria selectedCriteria = advancedCriteria;
        updateAdvancedFilterIndicator();
        filterExecutor.execute(() -> {
            List<MoneyTransaction> inRange = new ArrayList<>();
            for (MoneyTransaction tx : snapshot) {
                if (tx != null && PeriodRange.contains(tx.occurredAt, range[0], range[1])) {
                    inRange.add(tx);
                }
            }
            Map<String, List<MoneyTransaction>> parts = SplitSupport.partsByParent(inRange);
            List<MoneyTransaction> topLevel = selectedCriteria.apply(inRange);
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
                        // Count only the parts the active category/person filter selects.
                        if (!selectedCriteria.countsPart(child)) continue;
                        if (selectedFilter == -2 && !SplitSupport.matchesCategory(
                                child, null, selectedCategory)) continue;
                        if (child.type == TransactionType.INCOME) {
                            income += FinanceCalculator.incomeForReport(child);
                        } else {
                            expense += FinanceCalculator.expenseForReport(child);
                        }
                    }
                }
            }
            FilterResult filtered = new FilterResult(result, parts,
                SplitSupport.topLevel(snapshot).size(), income, expense,
                selectedCriteria.sortOrder == TransactionFilter.SortOrder.NEWEST
                    || selectedCriteria.sortOrder == TransactionFilter.SortOrder.OLDEST);
            android.app.Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                if (generation != filterGeneration || !isAdded() || getView() == null) return;
                renderFilteredTransactions(filtered);
            });
        });
    }

    private void renderFilteredTransactions(FilterResult filtered) {
        adapter.setItems(filtered.items, filtered.parts, filtered.showDateHeaders);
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

    private void updateAdvancedFilterIndicator() {
        if (advancedFilterBadge == null || layoutActiveFilters == null || textActiveFilters == null) {
            return;
        }
        boolean active = advancedCriteria.hasActiveFilters()
            || advancedCriteria.sortOrder != TransactionFilter.SortOrder.NEWEST;
        advancedFilterBadge.setVisibility(active ? View.VISIBLE : View.GONE);
        layoutActiveFilters.setVisibility(active ? View.VISIBLE : View.GONE);
        if (!active) return;

        List<String> descriptions = new ArrayList<>();
        if (advancedCriteria.type != null) {
            descriptions.add(getString(advancedCriteria.type == TransactionType.INCOME
                ? R.string.transaction_income : R.string.transaction_expense));
        }
        if (!advancedCriteria.categories.isEmpty()) {
            if (advancedCriteria.categories.size() <= 2) {
                for (String category : advancedCriteria.categories) {
                    descriptions.add(DisplayLabels.category(requireContext(), category));
                }
            } else {
                descriptions.add(getString(R.string.transactions_filter_categories_count,
                    advancedCriteria.categories.size()));
            }
        }
        if (!advancedCriteria.sources.isEmpty()) {
            if (advancedCriteria.sources.size() <= 2) {
                for (String source : advancedCriteria.sources) {
                    descriptions.add(DisplayLabels.sourceName(requireContext(), source));
                }
            } else {
                descriptions.add(getString(R.string.transactions_filter_sources_count,
                    advancedCriteria.sources.size()));
            }
        }
        if (advancedCriteria.minimumAmount != null && advancedCriteria.maximumAmount != null) {
            descriptions.add(getString(R.string.transactions_filter_amount_range,
                MoneyFormat.format(advancedCriteria.minimumAmount),
                MoneyFormat.format(advancedCriteria.maximumAmount)));
        } else if (advancedCriteria.minimumAmount != null) {
            descriptions.add(getString(R.string.transactions_filter_amount_from,
                MoneyFormat.format(advancedCriteria.minimumAmount)));
        } else if (advancedCriteria.maximumAmount != null) {
            descriptions.add(getString(R.string.transactions_filter_amount_to,
                MoneyFormat.format(advancedCriteria.maximumAmount)));
        }
        for (TransactionFilter.Kind kind : advancedCriteria.kinds) {
            descriptions.add(getString(DisplayLabels.filterKind(kind)));
        }
        if (advancedCriteria.debtPerson != null) {
            descriptions.add(getString(R.string.transactions_filter_person,
                advancedCriteria.debtPerson));
        }
        switch (advancedCriteria.sortOrder) {
            case OLDEST:
                descriptions.add(getString(R.string.transactions_filter_sort_oldest));
                break;
            case AMOUNT_DESC:
                descriptions.add(getString(R.string.transactions_filter_sort_amount_desc));
                break;
            case AMOUNT_ASC:
                descriptions.add(getString(R.string.transactions_filter_sort_amount_asc));
                break;
            case NEWEST:
            default:
                break;
        }
        String separator = getString(R.string.transactions_filter_list_separator);
        StringBuilder description = new StringBuilder();
        for (String item : descriptions) {
            if (description.length() > 0) description.append(separator);
            description.append(item);
        }
        textActiveFilters.setText(getString(R.string.transactions_active_filters, description));
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putString(STATE_PERIOD, selectedPeriod.name());
        outState.putLong(STATE_ANCHOR, selectedAnchor.toEpochDay());
        outState.putInt(STATE_TIME_MODE, timeMode);
        if (customStart != null) outState.putLong(STATE_CUSTOM_START, customStart.toEpochDay());
        if (customEnd != null) outState.putLong(STATE_CUSTOM_END, customEnd.toEpochDay());
        outState.putSerializable(STATE_ADVANCED_CRITERIA, advancedCriteria);
        outState.putInt(STATE_QUICK_FILTER, filterType);
        outState.putString(STATE_QUICK_CATEGORY, filterCategoryName);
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
        final boolean showDateHeaders;

        FilterResult(List<MoneyTransaction> items, Map<String, List<MoneyTransaction>> parts,
                     int totalCount, long income, long expense, boolean showDateHeaders) {
            this.items = items;
            this.parts = parts;
            this.totalCount = totalCount;
            this.income = income;
            this.expense = expense;
            this.showDateHeaders = showDateHeaders;
        }
    }

    static class TransactionAdapter extends RecyclerView.Adapter<TransactionAdapter.VH> {
        static final int TYPE_HEADER = 0;
        private static final int TYPE_TRANSACTION = 1;
        static final int TYPE_PART = 2;
        private List<Row> rows = new ArrayList<>();
        private boolean showDateHeaders = true;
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

        void setItems(List<MoneyTransaction> items, Map<String, List<MoneyTransaction>> parts,
                      boolean showDateHeaders) {
            this.partsByParent = parts;
            this.showDateHeaders = showDateHeaders;
            rows = new ArrayList<>();
            if (!showDateHeaders) {
                for (MoneyTransaction transaction : items) {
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
                notifyDataSetChanged();
                return;
            }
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
            if (position < 0 || position >= rows.size()) return false;
            if (!showDateHeaders) return !rows.get(position).part;
            return position == 0 || getItemViewType(position - 1) == TYPE_HEADER;
        }

        boolean isGroupEnd(int position) {
            if (position < 0 || position >= rows.size()) return false;
            if (!showDateHeaders) {
                return position == rows.size() - 1 || !rows.get(position + 1).part;
            }
            return position == rows.size() - 1 || getItemViewType(position + 1) == TYPE_HEADER;
        }

        private boolean hasDivider(int position) {
            if (position < 0 || position >= rows.size() - 1) return false;
            if (!showDateHeaders) return rows.get(position + 1).part;
            return getItemViewType(position) != TYPE_HEADER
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
            applyGroupShape(holder.itemView, isGroupStart(position), isGroupEnd(position),
                showDateHeaders);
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

        private static void applyGroupShape(View view, boolean start, boolean end,
                                            boolean showDateHeaders) {
            if (!(view instanceof MaterialCardView)) return;
            MaterialCardView card = (MaterialCardView) view;
            if (card.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams params =
                    (ViewGroup.MarginLayoutParams) card.getLayoutParams();
                int bottomMargin = !showDateHeaders && end
                    ? Math.round(8 * card.getResources().getDisplayMetrics().density) : 0;
                if (params.bottomMargin != bottomMargin) {
                    params.bottomMargin = bottomMargin;
                    card.setLayoutParams(params);
                }
            }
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
