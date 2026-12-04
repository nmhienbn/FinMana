package com.finmana.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.os.BundleCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.PeriodRange;
import com.finmana.app.data.TransactionFilter;
import com.finmana.app.data.TransactionListFilter;
import com.finmana.app.data.TransactionQuery;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A dismissable transaction preview which leaves the originating screen untouched. */
public final class FilteredTransactionsSheet extends BottomSheetDialogFragment {
    private static final String ARG_QUERY = "filtered_transaction_query";
    private static final String ARG_TITLE = "filtered_transaction_title";

    private final ExecutorService filterExecutor = Executors.newSingleThreadExecutor();
    private final List<MoneyTransaction> allTransactions = new ArrayList<>();
    private TransactionQuery query;
    private TransactionAdapter adapter;
    private RecyclerView recyclerView;
    private TextView emptyText;
    private TextView summaryText;
    private int filterGeneration;

    @NonNull
    public static FilteredTransactionsSheet newInstance(@NonNull TransactionQuery query,
                                                        @NonNull String title) {
        Bundle arguments = new Bundle();
        arguments.putSerializable(ARG_QUERY, query);
        arguments.putString(ARG_TITLE, title);
        FilteredTransactionsSheet sheet = new FilteredTransactionsSheet();
        sheet.setArguments(arguments);
        return sheet;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        query = BundleCompat.getSerializable(requireArguments(), ARG_QUERY, TransactionQuery.class);
        if (query == null) throw new IllegalArgumentException("A transaction query is required");
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        return new BottomSheetDialog(requireContext(), getTheme());
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_filtered_transactions, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ((TextView) view.findViewById(R.id.textFilteredTransactionTitle)).setText(
            requireArguments().getString(ARG_TITLE, ""));
        ((TextView) view.findViewById(R.id.textFilteredTransactionPeriod)).setText(periodLabel());
        summaryText = view.findViewById(R.id.textFilteredTransactionSummary);
        emptyText = view.findViewById(R.id.textFilteredTransactionsEmpty);
        recyclerView = view.findViewById(R.id.recyclerFilteredTransactions);
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new TransactionAdapter(transaction -> EditTransactionBottomSheet
            .newInstance(transaction).show(getChildFragmentManager(), "edit_transaction"),
            this::openSplitPart, this::applyFilters);
        recyclerView.setAdapter(adapter);
        recyclerView.addItemDecoration(new GroupedCardDecoration(recyclerView));

        ImageView icon = view.findViewById(R.id.imageFilteredTransactionIcon);
        if (query.category == null) {
            icon.setVisibility(View.GONE);
        } else {
            icon.setVisibility(View.VISIBLE);
            CategoryIcon.bind(icon, query.category);
        }
        view.findViewById(R.id.buttonOpenFilteredTransactionsTab).setOnClickListener(
            button -> openInTransactionsTab());

        MainViewModel viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        viewModel.activeTransactions.observe(getViewLifecycleOwner(), transactions -> {
            allTransactions.clear();
            if (transactions != null) allTransactions.addAll(transactions);
            applyFilters();
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!(getDialog() instanceof BottomSheetDialog)) return;
        BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        int height = Math.round(getResources().getDisplayMetrics().heightPixels * 0.9f);
        ViewGroup.LayoutParams layoutParams = sheet.getLayoutParams();
        layoutParams.height = height;
        sheet.setLayoutParams(layoutParams);
        BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
        behavior.setPeekHeight(height);
        behavior.setSkipCollapsed(true);
        behavior.setDraggable(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private void applyFilters() {
        if (adapter == null || query == null) return;
        final int generation = ++filterGeneration;
        final List<MoneyTransaction> snapshot = new ArrayList<>(allTransactions);
        final long[] range = queryRange();
        final TransactionFilter.Criteria criteria = new TransactionFilter.Builder()
            .withType(query.type)
            .withCategories(query.category == null ? null
                : Collections.singletonList(query.category))
            .withDebtPerson(query.debtPerson)
            .build();
        filterExecutor.execute(() -> {
            TransactionListFilter.Result filtered = TransactionListFilter.apply(snapshot,
                range[0], range[1], criteria, TransactionListFilter.QuickFilter.ALL, null, null);
            Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                if (generation != filterGeneration || !isAdded() || getView() == null) return;
                adapter.setItems(filtered.items, filtered.parts, filtered.showDateHeaders,
                    filtered.countedNet);
                summaryText.setText(getString(R.string.transactions_filter_summary,
                    filtered.items.size(), MoneyFormat.format(filtered.income),
                    MoneyFormat.format(filtered.expense)));
                boolean empty = filtered.items.isEmpty();
                emptyText.setVisibility(empty ? View.VISIBLE : View.GONE);
                recyclerView.setVisibility(empty ? View.GONE : View.VISIBLE);
            });
        });
    }

    private long[] queryRange() {
        ZoneId zone = ZoneId.systemDefault();
        if (query.periodMode == TransactionQuery.PeriodMode.PERIOD && query.period != null) {
            LocalDate anchor = query.anchor == null ? LocalDate.now() : query.anchor;
            return new long[]{PeriodRange.start(query.period, anchor, zone),
                PeriodRange.end(query.period, anchor, zone)};
        }
        if (query.periodMode == TransactionQuery.PeriodMode.CUSTOM
                && query.customStart != null && query.customEnd != null) {
            return new long[]{query.customStart.atStartOfDay(zone).toInstant().toEpochMilli(),
                query.customEnd.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()};
        }
        return new long[]{Long.MIN_VALUE, Long.MAX_VALUE};
    }

    @NonNull
    private String periodLabel() {
        Locale locale = Locale.getDefault();
        if (query.periodMode == TransactionQuery.PeriodMode.PERIOD && query.period != null) {
            LocalDate anchor = query.anchor == null ? LocalDate.now() : query.anchor;
            switch (query.period) {
                case DAY:
                    return anchor.equals(LocalDate.now()) ? getString(R.string.period_label_today)
                        : anchor.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale));
                case WEEK:
                    LocalDate start = anchor.minusDays(anchor.getDayOfWeek().getValue() - 1L);
                    return getString(R.string.period_label_week,
                        start.format(DateTimeFormatter.ofPattern("dd/MM", locale)),
                        start.plusDays(6).format(DateTimeFormatter.ofPattern("dd/MM", locale)));
                case MONTH:
                    return monthLabel(YearMonth.from(anchor));
                case QUARTER:
                    return getString(R.string.period_label_quarter,
                        ((anchor.getMonthValue() - 1) / 3) + 1, anchor.getYear());
                case YEAR:
                default:
                    return getString(R.string.period_label_year, anchor.getYear());
            }
        }
        if (query.periodMode == TransactionQuery.PeriodMode.CUSTOM
                && query.customStart != null && query.customEnd != null) {
            YearMonth month = YearMonth.from(query.customStart);
            if (query.customStart.equals(month.atDay(1))
                    && query.customEnd.equals(month.atEndOfMonth())) {
                return monthLabel(month);
            }
            return getString(R.string.period_label_custom_range,
                query.customStart.format(DateTimeFormatter.ofPattern("dd/MM", locale)),
                query.customEnd.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale)));
        }
        return getString(R.string.period_all_time);
    }

    @NonNull
    private String monthLabel(@NonNull YearMonth month) {
        return getString(R.string.period_label_month, month.getMonthValue(), month.getYear());
    }

    private void openSplitPart(@NonNull MoneyTransaction part) {
        Intent intent = new Intent(requireContext(), SplitTransactionActivity.class)
            .putExtra(SplitTransactionActivity.EXTRA_TRANSACTION_ID, part.id);
        MoneyTransaction parent = null;
        for (MoneyTransaction transaction : allTransactions) {
            if (transaction.syncId.equals(part.parentSyncId)) {
                parent = transaction;
                break;
            }
        }
        if (parent != null) {
            intent.putExtra(SplitTransactionActivity.EXTRA_TRANSACTION_ID, parent.id)
                .putExtra(SplitTransactionActivity.EXTRA_PART_SYNC_ID, part.syncId);
            startActivity(intent);
        }
    }

    private void openInTransactionsTab() {
        Activity activity = getActivity();
        dismiss();
        if (activity instanceof MainActivity) {
            ((MainActivity) activity).openTransactions(query);
        } else if (activity != null) {
            activity.startActivity(MainActivity.transactionsIntent(activity, query));
        }
    }

    @Override
    public void onDestroyView() {
        filterGeneration++;
        recyclerView = null;
        emptyText = null;
        summaryText = null;
        adapter = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        filterExecutor.shutdownNow();
        super.onDestroy();
    }
}
