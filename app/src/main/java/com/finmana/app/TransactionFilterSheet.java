package com.finmana.app;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.os.BundleCompat;

import com.finmana.app.data.TransactionFilter;
import com.finmana.app.data.TransactionType;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Material bottom sheet collecting a draft until the user explicitly applies it. */
public final class TransactionFilterSheet extends BottomSheetDialogFragment {
    private static final String ARG_REQUEST_KEY = "filter_request_key";
    private static final String ARG_CRITERIA = "filter_criteria";
    private static final String ARG_CATEGORIES = "filter_categories";
    private static final String ARG_SOURCES = "filter_sources";
    private static final String STATE_DRAFT = "filter_draft";
    public static final String RESULT_CRITERIA = "transaction_filter_criteria";

    private static final int[] KIND_CHIP_IDS = {
        R.id.chipFilterKindExpense, R.id.chipFilterKindBill, R.id.chipFilterKindLoan,
        R.id.chipFilterKindRepayment, R.id.chipFilterKindRepaymentReceived,
        R.id.chipFilterKindRefund, R.id.chipFilterKindTransfer, R.id.chipFilterKindIncome
    };
    private static final TransactionFilter.Kind[] KIND_VALUES = {
        TransactionFilter.Kind.EXPENSE, TransactionFilter.Kind.BILL_OR_ADVANCE,
        TransactionFilter.Kind.RECEIVABLE_LOAN, TransactionFilter.Kind.REPAYMENT,
        TransactionFilter.Kind.REPAYMENT_RECEIVED, TransactionFilter.Kind.REFUND,
        TransactionFilter.Kind.INTERNAL_TRANSFER, TransactionFilter.Kind.INCOME
    };

    private String requestKey;
    private ChipGroup typeGroup;
    private ChipGroup categoryGroup;
    private ChipGroup sourceGroup;
    private ChipGroup sortGroup;
    private TextInputEditText amountFrom;
    private TextInputEditText amountTo;
    private MaterialButton selectAllCategories;

    @NonNull
    public static TransactionFilterSheet newInstance(@NonNull String requestKey,
            @NonNull TransactionFilter.Criteria criteria, @NonNull List<String> categories,
            @NonNull List<String> sources) {
        Bundle arguments = new Bundle();
        arguments.putString(ARG_REQUEST_KEY, requestKey);
        arguments.putSerializable(ARG_CRITERIA, criteria);
        arguments.putStringArrayList(ARG_CATEGORIES, new ArrayList<>(categories));
        arguments.putStringArrayList(ARG_SOURCES, new ArrayList<>(sources));
        TransactionFilterSheet sheet = new TransactionFilterSheet();
        sheet.setArguments(arguments);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_transaction_filter, container, false);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        return new BottomSheetDialog(requireContext(), getTheme());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        requestKey = requireArguments().getString(ARG_REQUEST_KEY, "transaction_filter");
        typeGroup = view.findViewById(R.id.chipGroupFilterType);
        categoryGroup = view.findViewById(R.id.chipGroupFilterCategories);
        sourceGroup = view.findViewById(R.id.chipGroupFilterSources);
        sortGroup = view.findViewById(R.id.chipGroupFilterSort);
        amountFrom = view.findViewById(R.id.editFilterAmountFrom);
        amountTo = view.findViewById(R.id.editFilterAmountTo);
        selectAllCategories = view.findViewById(R.id.buttonFilterSelectAllCategories);
        AmountInputFormatter.attach(amountFrom);
        AmountInputFormatter.attach(amountTo);

        TransactionFilter.Criteria draft = savedInstanceState == null
            ? criteriaFrom(requireArguments(), ARG_CRITERIA)
            : criteriaFrom(savedInstanceState, STATE_DRAFT);
        populateValues(categoryGroup, requireArguments().getStringArrayList(ARG_CATEGORIES),
            draft.categories, true);
        populateValues(sourceGroup, requireArguments().getStringArrayList(ARG_SOURCES),
            draft.sources, false);
        renderCriteria(draft);

        selectAllCategories.setOnClickListener(v -> {
            boolean selectAll = categoryGroup.getCheckedChipIds().size()
                != categoryGroup.getChildCount();
            setAllChecked(categoryGroup, selectAll);
            updateSelectAllLabel();
        });
        categoryGroup.setOnCheckedStateChangeListener((group, checkedIds) ->
            updateSelectAllLabel());
        view.findViewById(R.id.buttonFilterReset).setOnClickListener(v ->
            renderCriteria(TransactionFilter.Criteria.DEFAULT));
        view.findViewById(R.id.buttonFilterApply).setOnClickListener(v -> apply());
        updateSelectAllLabel();
    }

    @Override
    public void onStart() {
        super.onStart();
        BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
        if (dialog == null) return;
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private void populateValues(ChipGroup group, @Nullable List<String> values,
                                Set<String> selected, boolean category) {
        if (values == null) return;
        for (String value : values) {
            if (value == null || value.trim().isEmpty()) continue;
            Chip chip = new Chip(requireContext());
            chip.setText(category ? DisplayLabels.category(requireContext(), value)
                : DisplayLabels.sourceName(requireContext(), value));
            chip.setTag(value);
            chip.setCheckable(true);
            chip.setChecked(selected.contains(value));
            if (category) {
                chip.setChipIconResource(CategoryIconDrawables.forKey(
                    com.finmana.app.data.CategoryVisuals.iconKeyFor(null, value)));
                chip.setChipIconVisible(true);
            }
            group.addView(chip);
        }
    }

    private void renderCriteria(TransactionFilter.Criteria criteria) {
        int typeId = criteria.type == TransactionType.EXPENSE ? R.id.chipFilterTypeExpense
            : criteria.type == TransactionType.INCOME ? R.id.chipFilterTypeIncome
            : R.id.chipFilterTypeAll;
        typeGroup.check(typeId);
        checkValues(categoryGroup, criteria.categories);
        checkValues(sourceGroup, criteria.sources);
        for (int i = 0; i < KIND_CHIP_IDS.length; i++) {
            ((Chip) requireView().findViewById(KIND_CHIP_IDS[i]))
                .setChecked(criteria.kinds.contains(KIND_VALUES[i]));
        }
        amountFrom.setText(criteria.minimumAmount == null ? ""
            : MoneyFormat.group(criteria.minimumAmount));
        amountTo.setText(criteria.maximumAmount == null ? ""
            : MoneyFormat.group(criteria.maximumAmount));
        int sortId;
        switch (criteria.sortOrder) {
            case OLDEST:
                sortId = R.id.chipFilterSortOldest;
                break;
            case AMOUNT_DESC:
                sortId = R.id.chipFilterSortAmountDesc;
                break;
            case AMOUNT_ASC:
                sortId = R.id.chipFilterSortAmountAsc;
                break;
            case NEWEST:
            default:
                sortId = R.id.chipFilterSortNewest;
                break;
        }
        sortGroup.check(sortId);
        updateSelectAllLabel();
    }

    private void apply() {
        TransactionType type = null;
        int typeId = typeGroup.getCheckedChipId();
        if (typeId == R.id.chipFilterTypeExpense) type = TransactionType.EXPENSE;
        else if (typeId == R.id.chipFilterTypeIncome) type = TransactionType.INCOME;

        Set<TransactionFilter.Kind> kinds = new LinkedHashSet<>();
        for (int i = 0; i < KIND_CHIP_IDS.length; i++) {
            if (((Chip) requireView().findViewById(KIND_CHIP_IDS[i])).isChecked()) {
                kinds.add(KIND_VALUES[i]);
            }
        }
        TransactionFilter.SortOrder sort;
        int sortId = sortGroup.getCheckedChipId();
        if (sortId == R.id.chipFilterSortOldest) sort = TransactionFilter.SortOrder.OLDEST;
        else if (sortId == R.id.chipFilterSortAmountDesc) {
            sort = TransactionFilter.SortOrder.AMOUNT_DESC;
        } else if (sortId == R.id.chipFilterSortAmountAsc) {
            sort = TransactionFilter.SortOrder.AMOUNT_ASC;
        } else {
            sort = TransactionFilter.SortOrder.NEWEST;
        }

        Long minimum = optionalAmount(amountFrom);
        Long maximum = optionalAmount(amountTo);
        TransactionFilter.Criteria result = new TransactionFilter.Builder()
            .withType(type)
            .withCategories(checkedValues(categoryGroup))
            .withSources(checkedValues(sourceGroup))
            .withKinds(kinds)
            .withAmountRange(minimum, maximum)
            .withSortOrder(sort)
            .build();
        // Person drill-down is not exposed as a chip; replace it whenever a new sheet is applied.
        Bundle payload = new Bundle();
        payload.putSerializable(RESULT_CRITERIA, result);
        getParentFragmentManager().setFragmentResult(requestKey, payload);
        dismiss();
    }

    @Nullable
    private static Long optionalAmount(TextInputEditText input) {
        String text = input.getText() == null ? "" : input.getText().toString().trim();
        return text.isEmpty() ? null : AmountInputFormatter.parse(text);
    }

    private static Set<String> checkedValues(ChipGroup group) {
        Set<String> result = new LinkedHashSet<>();
        for (int id : group.getCheckedChipIds()) {
            Chip chip = group.findViewById(id);
            if (chip != null && chip.getTag() instanceof String) {
                result.add((String) chip.getTag());
            }
        }
        return result;
    }

    private static void checkValues(ChipGroup group, Set<String> selected) {
        for (int i = 0; i < group.getChildCount(); i++) {
            Chip chip = (Chip) group.getChildAt(i);
            chip.setChecked(chip.getTag() instanceof String
                && selected.contains(chip.getTag()));
        }
    }

    private static void setAllChecked(ChipGroup group, boolean checked) {
        for (int i = 0; i < group.getChildCount(); i++) {
            ((Chip) group.getChildAt(i)).setChecked(checked);
        }
    }

    private void updateSelectAllLabel() {
        if (selectAllCategories == null || categoryGroup == null) return;
        boolean all = categoryGroup.getChildCount() > 0
            && categoryGroup.getCheckedChipIds().size() == categoryGroup.getChildCount();
        selectAllCategories.setText(all ? R.string.transactions_filter_clear_selection
            : R.string.transactions_filter_select_all);
    }

    @NonNull
    private static TransactionFilter.Criteria criteriaFrom(@NonNull Bundle bundle,
                                                            @NonNull String key) {
        TransactionFilter.Criteria criteria = BundleCompat.getSerializable(bundle, key,
            TransactionFilter.Criteria.class);
        return criteria == null ? TransactionFilter.Criteria.DEFAULT : criteria;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putSerializable(STATE_DRAFT, currentDraft());
        super.onSaveInstanceState(outState);
    }

    private TransactionFilter.Criteria currentDraft() {
        Set<String> categories = categoryGroup == null ? Collections.emptySet()
            : checkedValues(categoryGroup);
        Set<String> sources = sourceGroup == null ? Collections.emptySet()
            : checkedValues(sourceGroup);
        Set<TransactionFilter.Kind> kinds = new LinkedHashSet<>();
        if (getView() != null) {
            for (int i = 0; i < KIND_CHIP_IDS.length; i++) {
                if (((Chip) requireView().findViewById(KIND_CHIP_IDS[i])).isChecked()) {
                    kinds.add(KIND_VALUES[i]);
                }
            }
        }
        return new TransactionFilter.Builder()
            .withType(typeGroup == null || typeGroup.getCheckedChipId() == R.id.chipFilterTypeAll
                ? null : typeGroup.getCheckedChipId() == R.id.chipFilterTypeExpense
                ? TransactionType.EXPENSE : TransactionType.INCOME)
            .withCategories(categories)
            .withSources(sources)
            .withKinds(kinds)
            .withAmountRange(amountFrom == null ? null : optionalAmount(amountFrom),
                amountTo == null ? null : optionalAmount(amountTo))
            .withSortOrder(sortOrder())
            .build();
    }

    private TransactionFilter.SortOrder sortOrder() {
        if (sortGroup == null) return TransactionFilter.SortOrder.NEWEST;
        int id = sortGroup.getCheckedChipId();
        if (id == R.id.chipFilterSortOldest) return TransactionFilter.SortOrder.OLDEST;
        if (id == R.id.chipFilterSortAmountDesc) return TransactionFilter.SortOrder.AMOUNT_DESC;
        if (id == R.id.chipFilterSortAmountAsc) return TransactionFilter.SortOrder.AMOUNT_ASC;
        return TransactionFilter.SortOrder.NEWEST;
    }
}
