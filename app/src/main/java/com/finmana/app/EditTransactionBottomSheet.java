package com.finmana.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.transition.TransitionManager;

import com.finmana.app.data.Category;
import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.TransactionType;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class EditTransactionBottomSheet extends BottomSheetDialogFragment {
    private static final String ARG_PREFIX = "transaction_";

    private MainViewModel viewModel;
    private MoneyTransaction transaction;
    private final List<MoneyTransaction> allTransactions = new ArrayList<>();
    private final List<Category> categories = new ArrayList<>();
    private final Map<String, String> debtOptions = new LinkedHashMap<>();
    private final List<DisplayLabels.PurposeOption> purposeOptions = new ArrayList<>();
    private String selectedCategory;
    private String selectedPurpose = DisplayLabels.PURPOSE_REGULAR;

    private TextInputEditText editNote;
    private ChipGroup chipGroupCategories;
    private LinearLayout layoutAddCategory;
    private TextInputLayout inputNewCategory;
    private TextInputEditText editNewCategory;
    private TextInputEditText editAdvancedAmount;
    private TextInputEditText editDebtParty;
    private MaterialAutoCompleteTextView editReimbursement;
    private MaterialAutoCompleteTextView editPurpose;
    private LinearLayout layoutAdvance;
    private TextInputLayout inputReimbursement;
    private LinearLayout layoutInternal;
    private TextInputEditText editAccountFrom;
    private TextInputEditText editAccountTo;
    private LinearLayout advancedContent;
    private ViewGroup editContent;
    private View buttonAdvanced;
    private View buttonRaw;
    private ImageView imageAdvancedChevron;
    private ImageView imageRawChevron;
    private TextView textRaw;

    public static EditTransactionBottomSheet newInstance(MoneyTransaction tx) {
        EditTransactionBottomSheet sheet = new EditTransactionBottomSheet();
        Bundle args = new Bundle();
        args.putLong(ARG_PREFIX + "id", tx.id);
        args.putLong(ARG_PREFIX + "amount", tx.amount);
        args.putLong(ARG_PREFIX + "occurredAt", tx.occurredAt);
        args.putLong(ARG_PREFIX + "advancedAmount", tx.advancedAmount);
        args.putString(ARG_PREFIX + "type", tx.type.name());
        args.putString(ARG_PREFIX + "syncId", tx.syncId);
        args.putString(ARG_PREFIX + "sourcePackage", tx.sourcePackage);
        args.putString(ARG_PREFIX + "sourceName", tx.sourceName);
        args.putString(ARG_PREFIX + "rawNotification", tx.rawNotification);
        args.putString(ARG_PREFIX + "note", tx.note);
        args.putString(ARG_PREFIX + "category", tx.category);
        args.putString(ARG_PREFIX + "parser", tx.parser);
        args.putString(ARG_PREFIX + "fingerprint", tx.fingerprint);
        args.putString(ARG_PREFIX + "debtParty", tx.debtParty);
        args.putString(ARG_PREFIX + "reimbursement", tx.reimbursementForSyncId);
        args.putString(ARG_PREFIX + "debtKind", tx.debtKind);
        args.putString(ARG_PREFIX + "accountFrom", tx.accountFrom);
        args.putString(ARG_PREFIX + "accountTo", tx.accountTo);
        args.putBoolean(ARG_PREFIX + "synced", tx.synced);
        args.putBoolean(ARG_PREFIX + "internalTransfer", tx.internalTransfer);
        args.putString(ARG_PREFIX + "parentSyncId", tx.parentSyncId);
        args.putLong(ARG_PREFIX + "splitTotal", tx.splitTotal);
        args.putInt(ARG_PREFIX + "splitPosition", tx.splitPosition);
        args.putLong(ARG_PREFIX + "localRevision", tx.localRevision);
        sheet.setArguments(args);
        return sheet;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle args = requireArguments();
        transaction = new MoneyTransaction();
        transaction.id = args.getLong(ARG_PREFIX + "id");
        transaction.amount = args.getLong(ARG_PREFIX + "amount");
        transaction.occurredAt = args.getLong(ARG_PREFIX + "occurredAt");
        transaction.advancedAmount = args.getLong(ARG_PREFIX + "advancedAmount");
        transaction.type = TransactionType.valueOf(args.getString(ARG_PREFIX + "type", "EXPENSE"));
        transaction.syncId = args.getString(ARG_PREFIX + "syncId", "");
        transaction.sourcePackage = args.getString(ARG_PREFIX + "sourcePackage", "");
        transaction.sourceName = args.getString(ARG_PREFIX + "sourceName", "");
        transaction.rawNotification = args.getString(ARG_PREFIX + "rawNotification", "");
        transaction.note = args.getString(ARG_PREFIX + "note", "");
        transaction.category = args.getString(ARG_PREFIX + "category", "Chưa phân loại");
        transaction.parser = args.getString(ARG_PREFIX + "parser", "");
        transaction.fingerprint = args.getString(ARG_PREFIX + "fingerprint", "");
        transaction.debtParty = args.getString(ARG_PREFIX + "debtParty", "");
        transaction.reimbursementForSyncId = args.getString(ARG_PREFIX + "reimbursement", "");
        transaction.debtKind = args.getString(ARG_PREFIX + "debtKind", MoneyTransaction.DEBT_KIND_NONE);
        transaction.accountFrom = args.getString(ARG_PREFIX + "accountFrom", "");
        transaction.accountTo = args.getString(ARG_PREFIX + "accountTo", "");
        transaction.synced = args.getBoolean(ARG_PREFIX + "synced");
        transaction.internalTransfer = args.getBoolean(ARG_PREFIX + "internalTransfer");
        transaction.parentSyncId = args.getString(ARG_PREFIX + "parentSyncId", "");
        transaction.splitTotal = args.getLong(ARG_PREFIX + "splitTotal");
        transaction.splitPosition = args.getInt(ARG_PREFIX + "splitPosition");
        transaction.localRevision = args.getLong(ARG_PREFIX + "localRevision");
        selectedCategory = transaction.category;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_edit_transaction, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        bindViews(view);
        bindHeader();
        bindAdvanced();
        bindRawNotification();
        bindCategoryEditor();
        bindSplitControls();

        renderCategoryChips();
        viewModel.activeTransactions.observe(getViewLifecycleOwner(), items -> {
            allTransactions.clear();
            if (items != null) allTransactions.addAll(items);
            renderDebtOptions();
            renderCategoryChips();
            renderSplitDetails();
        });
        viewModel.categories.observe(getViewLifecycleOwner(), items -> {
            categories.clear();
            if (items != null) categories.addAll(items);
            renderCategoryChips();
        });

        view.findViewById(R.id.buttonCancelEdit).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.buttonSaveEdit).setOnClickListener(v -> save());
        view.findViewById(R.id.buttonAllocateRepayment).setOnClickListener(v -> openAllocationPicker());
    }

    private void bindViews(View view) {
        editNote = view.findViewById(R.id.editNote);
        chipGroupCategories = view.findViewById(R.id.chipGroupCategories);
        layoutAddCategory = view.findViewById(R.id.layoutAddCategory);
        inputNewCategory = view.findViewById(R.id.inputNewCategory);
        editNewCategory = view.findViewById(R.id.editNewCategory);
        editAdvancedAmount = view.findViewById(R.id.editAdvancedAmount);
        editDebtParty = view.findViewById(R.id.editDebtParty);
        editReimbursement = view.findViewById(R.id.editReimbursement);
        editPurpose = view.findViewById(R.id.editTransactionPurpose);
        layoutAdvance = view.findViewById(R.id.layoutAdvance);
        inputReimbursement = view.findViewById(R.id.inputReimbursement);
        layoutInternal = view.findViewById(R.id.layoutInternalTransfer);
        editAccountFrom = view.findViewById(R.id.editAccountFrom);
        editAccountTo = view.findViewById(R.id.editAccountTo);
        advancedContent = view.findViewById(R.id.layoutAdvancedContent);
        editContent = view.findViewById(R.id.layoutEditTransactionContent);
        buttonAdvanced = view.findViewById(R.id.buttonAdvanced);
        buttonRaw = view.findViewById(R.id.buttonRawNotification);
        imageAdvancedChevron = view.findViewById(R.id.imageAdvancedChevron);
        imageRawChevron = view.findViewById(R.id.imageRawChevron);
        textRaw = view.findViewById(R.id.textRawNotification);
    }

    private void bindHeader() {
        boolean income = transaction.type == TransactionType.INCOME;
        TextView amount = requireView().findViewById(R.id.textEditAmount);
        amount.setText(MoneyFormat.signed(transaction.amount, income));
        amount.setTextColor(income ? ContextCompat.getColor(requireContext(), R.color.color_income)
            : MaterialColors.getColor(amount, com.google.android.material.R.attr.colorOnSurface));
        String type = getString(income ? R.string.transaction_income : R.string.transaction_expense);
        String time = new SimpleDateFormat("HH:mm · dd/MM/yyyy", Locale.getDefault())
            .format(new Date(transaction.occurredAt));
        ((TextView) requireView().findViewById(R.id.textEditMeta)).setText(
            getString(R.string.transaction_details_multiline, type,
                DisplayLabels.sourceName(requireContext(), transaction.sourceName), time));
        editNote.setText(transaction.note);
        editNote.setSelection(editNote.length());
    }

    private void bindSplitControls() {
        View splitButton = requireView().findViewById(R.id.buttonSplitTransaction);
        splitButton.setVisibility(transaction.internalTransfer || transaction.isSplitParent()
            || transaction.isSplitPart() || transaction.isPayable() ? View.GONE : View.VISIBLE);
        View shareButton = requireView().findViewById(R.id.buttonShareBill);
        shareButton.setVisibility(transaction.type == TransactionType.EXPENSE
            && !transaction.internalTransfer && !transaction.isSplitPart() && !transaction.isPayable()
            ? View.VISIBLE : View.GONE);
        shareButton.setOnClickListener(v -> {
            startActivity(new android.content.Intent(requireContext(), ShareBillActivity.class)
                .putExtra(ShareBillActivity.EXTRA_TRANSACTION_ID, transaction.id));
            dismiss();
        });
        splitButton.setOnClickListener(v -> {
            if (hasRepaymentLinks()) {
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.split_linked_debt_title)
                    .setMessage(R.string.split_linked_debt_edit_message)
                    .setPositiveButton(R.string.action_continue, (d, w) -> openSplitEditor(true))
                    .setNegativeButton(R.string.action_cancel, null)
                    .show();
            } else openSplitEditor();
        });
        requireView().findViewById(R.id.buttonEditSplitDetails).setOnClickListener(v -> openSplitEditor());
        if (transaction.isSplitParent()) {
            ((TextInputLayout) requireView().findViewById(R.id.inputEditNote)).setHint(
                R.string.split_shared_note);
            requireView().findViewById(R.id.label_transaction_category).setVisibility(View.GONE);
            View chips = requireView().findViewById(R.id.chipGroupCategories);
            if (chips.getParent() instanceof View) ((View) chips.getParent()).setVisibility(View.GONE);
            layoutAddCategory.setVisibility(View.GONE);
            buttonAdvanced.setVisibility(View.GONE);
            advancedContent.setVisibility(View.GONE);
        }
        renderSplitDetails();
    }

    private boolean hasRepaymentLinks() {
        if (transaction.isAdvance() || transaction.isReimbursement()) return true;
        for (MoneyTransaction other : allTransactions) {
            if (transaction.syncId.equals(other.reimbursementForSyncId)) return true;
        }
        return false;
    }

    private void openSplitEditor() {
        openSplitEditor(false);
    }

    private void openSplitEditor(boolean linksConfirmed) {
        startActivity(new android.content.Intent(requireContext(), SplitTransactionActivity.class)
            .putExtra(SplitTransactionActivity.EXTRA_TRANSACTION_ID, transaction.id)
            .putExtra(SplitTransactionActivity.EXTRA_LINKS_CONFIRMED, linksConfirmed));
        dismiss();
    }

    private void renderSplitDetails() {
        if (getView() == null) return;
        View card = requireView().findViewById(R.id.cardSplitDetails);
        if (!transaction.isSplitParent()) {
            card.setVisibility(View.GONE);
            return;
        }
        card.setVisibility(View.VISIBLE);
        LinearLayout container = requireView().findViewById(R.id.layoutSplitDetails);
        container.removeAllViews();
        List<MoneyTransaction> parts = SplitSupport.partsByParent(allTransactions).get(transaction.syncId);
        if (parts == null) return;
        for (MoneyTransaction part : parts) {
            TextView row = new TextView(requireContext());
            String note = part.note.trim().isEmpty() ? getString(R.string.note_missing) : part.note.trim();
            row.setText(getString(R.string.split_part_summary,
                DisplayLabels.category(requireContext(), part.category), note,
                MoneyFormat.format(part.amount)));
            row.setTextAppearance(R.style.TextAppearance_FinMana_Body);
            row.setTextColor(MaterialColors.getColor(row,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
            row.setPadding(0, 8, 0, 8);
            container.addView(row);
        }
    }

    private void bindAdvanced() {
        AmountInputFormatter.attach(editAdvancedAmount);
        if (transaction.advancedAmount > 0) {
            editAdvancedAmount.setText(MoneyFormat.group(transaction.advancedAmount));
        }
        editDebtParty.setText(transaction.debtParty);
        editAccountFrom.setText(transaction.accountFrom);
        editAccountTo.setText(transaction.accountTo);

        purposeOptions.clear();
        List<String> purposeLabels = new ArrayList<>();
        for (DisplayLabels.PurposeOption option : DisplayLabels.purposes(requireContext())) {
            boolean included = DisplayLabels.PURPOSE_REGULAR.equals(option.canonicalValue)
                || DisplayLabels.PURPOSE_INTERNAL_TRANSFER.equals(option.canonicalValue)
                || (transaction.type == TransactionType.EXPENSE
                    ? DisplayLabels.PURPOSE_ADVANCE.equals(option.canonicalValue)
                        || DisplayLabels.PURPOSE_PAYABLE_REPAYMENT.equals(option.canonicalValue)
                    : DisplayLabels.PURPOSE_REIMBURSEMENT.equals(option.canonicalValue));
            if (included) {
                purposeOptions.add(option);
                purposeLabels.add(option.displayLabel);
            }
        }
        editPurpose.setAdapter(new NonFilteringArrayAdapter<>(requireContext(),
            android.R.layout.simple_dropdown_item_1line, purposeLabels));
        selectedPurpose = transaction.internalTransfer ? DisplayLabels.PURPOSE_INTERNAL_TRANSFER
            : transaction.isAdvance() ? DisplayLabels.PURPOSE_ADVANCE
            : transaction.isReimbursement() ? DisplayLabels.PURPOSE_REIMBURSEMENT
            : transaction.type == TransactionType.EXPENSE && transaction.isRepayment()
                ? DisplayLabels.PURPOSE_PAYABLE_REPAYMENT
            : DisplayLabels.PURPOSE_REGULAR;
        editPurpose.setText(DisplayLabels.purpose(requireContext(), selectedPurpose), false);
        showPurpose(selectedPurpose);
        editPurpose.setOnItemClickListener((parent, selectedView, position, id) -> {
            selectedPurpose = purposeOptions.get(position).canonicalValue;
            showPurpose(selectedPurpose);
        });

        boolean expanded = transaction.isAdvance() || transaction.isRepayment()
            || transaction.internalTransfer;
        setAdvancedExpanded(expanded);
        buttonAdvanced.setOnClickListener(v ->
            setAdvancedExpanded(advancedContent.getVisibility() != View.VISIBLE));
    }

    private void setAdvancedExpanded(boolean expanded) {
        TransitionManager.beginDelayedTransition(editContent);
        advancedContent.setVisibility(expanded ? View.VISIBLE : View.GONE);
        imageAdvancedChevron.animate().rotation(expanded ? 270f : 90f).start();
        buttonAdvanced.setContentDescription(getString(expanded
            ? R.string.advanced_options_collapse : R.string.advanced_options_expand));
    }

    private void showPurpose(String purpose) {
        boolean advance = DisplayLabels.PURPOSE_ADVANCE.equals(purpose);
        boolean reimbursement = DisplayLabels.PURPOSE_REIMBURSEMENT.equals(purpose)
            || DisplayLabels.PURPOSE_PAYABLE_REPAYMENT.equals(purpose);
        boolean internal = DisplayLabels.PURPOSE_INTERNAL_TRANSFER.equals(purpose);
        layoutAdvance.setVisibility(advance ? View.VISIBLE : View.GONE);
        inputReimbursement.setVisibility(reimbursement ? View.VISIBLE : View.GONE);
        requireView().findViewById(R.id.buttonAllocateRepayment).setVisibility(
            reimbursement ? View.VISIBLE : View.GONE);
        inputReimbursement.setHint(DisplayLabels.PURPOSE_PAYABLE_REPAYMENT.equals(purpose)
            ? R.string.payable_reimbursement_hint : R.string.reimbursement_hint);
        layoutInternal.setVisibility(internal ? View.VISIBLE : View.GONE);
        renderDebtOptions();
    }

    private void bindRawNotification() {
        textRaw.setText(transaction.rawNotification);
        buttonRaw.setVisibility(transaction.rawNotification.isEmpty() ? View.GONE : View.VISIBLE);
        buttonRaw.setOnClickListener(v -> {
            boolean showing = textRaw.getVisibility() == View.VISIBLE;
            TransitionManager.beginDelayedTransition(editContent);
            textRaw.setVisibility(showing ? View.GONE : View.VISIBLE);
            imageRawChevron.animate().rotation(showing ? 90f : 270f).start();
            buttonRaw.setContentDescription(getString(showing ? R.string.show_raw_notification
                : R.string.hide_raw_notification));
        });
    }

    private void bindCategoryEditor() {
        requireView().findViewById(R.id.buttonCancelCategory).setOnClickListener(v -> {
            layoutAddCategory.setVisibility(View.GONE);
            editNewCategory.setText("");
            inputNewCategory.setError(null);
        });
        requireView().findViewById(R.id.buttonConfirmCategory).setOnClickListener(v -> {
            String name = editNewCategory.getText() == null ? ""
                : editNewCategory.getText().toString().trim();
            inputNewCategory.setError(name.isEmpty() ? getString(R.string.category_name_required) : null);
            if (name.isEmpty()) return;
            viewModel.addCategory(name, transaction.type);
            selectedCategory = name;
            editNewCategory.setText("");
            layoutAddCategory.setVisibility(View.GONE);
            renderCategoryChips();
        });
    }

    private void renderCategoryChips() {
        if (transaction.isSplitParent()) return;
        if (chipGroupCategories == null || getContext() == null) return;
        chipGroupCategories.removeAllViews();
        Map<String, Integer> usage = new HashMap<>();
        for (MoneyTransaction item : allTransactions) {
            if (item.type == transaction.type && item.category != null && !item.category.trim().isEmpty()
                    && !MoneyTransaction.SPLIT_CATEGORY.equals(item.category)) {
                usage.put(item.category, usage.getOrDefault(item.category, 0) + 1);
            }
        }
        Set<String> names = new LinkedHashSet<>(usage.keySet());
        for (Category category : categories) {
            if (transaction.type.name().equals(category.typeStr)) names.add(category.name);
        }
        if (selectedCategory != null && !selectedCategory.trim().isEmpty()) names.add(selectedCategory);
        List<String> ordered = new ArrayList<>(names);
        ordered.sort((left, right) -> {
            int count = Integer.compare(usage.getOrDefault(right, 0), usage.getOrDefault(left, 0));
            return count != 0 ? count : left.compareToIgnoreCase(right);
        });

        int selectedId = View.NO_ID;
        for (String name : ordered) {
            Chip chip = new Chip(requireContext());
            chip.setId(View.generateViewId());
            chip.setTag(name);
            chip.setText(DisplayLabels.category(requireContext(), name));
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            chip.setOnClickListener(v -> selectedCategory = name);
            chipGroupCategories.addView(chip);
            if (name.equals(selectedCategory)) selectedId = chip.getId();
        }
        if (selectedId != View.NO_ID) chipGroupCategories.check(selectedId);

        Chip add = new Chip(requireContext());
        add.setText(R.string.add_category);
        add.setCheckable(false);
        add.setOnClickListener(v -> {
            layoutAddCategory.setVisibility(View.VISIBLE);
            editNewCategory.requestFocus();
        });
        chipGroupCategories.addView(add);
    }

    private void renderDebtOptions() {
        if (editReimbursement == null || getContext() == null) return;
        debtOptions.clear();
        debtOptions.putAll(DebtOptionsHelper.bind(requireContext(), editReimbursement,
            allTransactions, transaction.reimbursementForSyncId,
            DisplayLabels.PURPOSE_PAYABLE_REPAYMENT.equals(selectedPurpose)));
    }

    private void openAllocationPicker() {
        List<com.finmana.app.data.RepaymentAllocator.OpenDebt> open =
            com.finmana.app.data.RepaymentAllocator.openDebts(transaction.type, allTransactions);
        if (open.isEmpty()) {
            android.widget.Toast.makeText(requireContext(), R.string.debt_no_unlinked_income,
                android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[open.size()];
        boolean[] checked = new boolean[open.size()];
        for (int i = 0; i < open.size(); i++) {
            com.finmana.app.data.RepaymentAllocator.OpenDebt debt = open.get(i);
            String date = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                .format(new Date(debt.occurredAt));
            labels[i] = getString(R.string.debt_option_label,
                debt.counterparty.isEmpty() ? getString(R.string.debt_unknown_party) : debt.counterparty,
                MoneyFormat.format(debt.remainingAmount), date);
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.repayment_choose_debts)
            .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.repayment_confirm, (dialog, which) -> {
                List<String> selected = new ArrayList<>();
                for (int i = 0; i < checked.length; i++) if (checked[i]) selected.add(open.get(i).syncId);
                if (selected.isEmpty()) {
                    android.widget.Toast.makeText(requireContext(), R.string.repayment_none_selected,
                        android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                com.finmana.app.data.RepaymentAllocator.Result result =
                    com.finmana.app.data.RepaymentAllocator.allocateSelected(
                        transaction.type, transaction.amount, open, selected);
                viewModel.applyRepayment(transaction.id, result);
                dismiss();
            })
            .show();
    }

    private void save() {
        String note = editNote.getText() == null ? "" : editNote.getText().toString();
        String category = selectedCategory == null || selectedCategory.trim().isEmpty()
            ? "Chưa phân loại" : selectedCategory.trim();
        boolean isAdvance = DisplayLabels.PURPOSE_ADVANCE.equals(selectedPurpose);
        boolean isReimbursement = DisplayLabels.PURPOSE_REIMBURSEMENT.equals(selectedPurpose)
            || DisplayLabels.PURPOSE_PAYABLE_REPAYMENT.equals(selectedPurpose);
        boolean isInternal = DisplayLabels.PURPOSE_INTERNAL_TRANSFER.equals(selectedPurpose);
        long advanced = isAdvance ? AmountInputFormatter.parse(editAdvancedAmount.getText() == null
            ? "" : editAdvancedAmount.getText().toString()) : 0;
        String debtParty = editDebtParty.getText() == null ? "" : editDebtParty.getText().toString();
        String reimbursementId = "";
        if (isReimbursement && editReimbursement.getText() != null) {
            reimbursementId = debtOptions.getOrDefault(editReimbursement.getText().toString(), "");
        }
        String accountFrom = editAccountFrom.getText() == null ? "" : editAccountFrom.getText().toString();
        String accountTo = editAccountTo.getText() == null ? "" : editAccountTo.getText().toString();
        viewModel.updateFinancialDetails(transaction, note, category, advanced, debtParty,
            reimbursementId, isInternal, accountFrom, accountTo);
        dismiss();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
            FrameLayout bottomSheet = dialog.findViewById(
                com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(bottomSheet);
                behavior.setSkipCollapsed(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                        | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            }
        }
    }
}
