package com.finmana.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.transition.TransitionManager;

import com.finmana.app.data.Category;
import com.finmana.app.data.DebtNames;
import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.TransactionKind;
import com.finmana.app.data.TransactionKindMapper;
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
import java.util.Date;
import java.util.EnumMap;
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
    private final Map<TransactionKind, Chip> kindChips = new EnumMap<>(TransactionKind.class);
    private String selectedCategory;
    private TransactionKind selectedKind;
    private boolean kindTouched;
    private boolean kindSelectionLocked;

    private TextInputEditText editNote;
    private MaterialAutoCompleteTextView dropdownCategory;
    private TextInputEditText editAdvancedAmount;
    private MaterialAutoCompleteTextView editDebtParty;
    private MaterialAutoCompleteTextView editReimbursement;
    private MaterialAutoCompleteTextView editAccountFrom;
    private MaterialAutoCompleteTextView editAccountTo;
    private TextInputLayout inputAdvancedAmount;
    private TextInputLayout inputDebtParty;
    private TextInputLayout inputReimbursement;
    private LinearLayout layoutAdvance;
    private LinearLayout layoutBill;
    private LinearLayout layoutInternal;
    private ChipGroup kindGroup;
    private TextView kindDescription;
    private ViewGroup editContent;
    private View buttonRaw;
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
        selectedKind = TransactionKindMapper.fromTransaction(transaction);
        kindSelectionLocked = transaction.isSplitParent() || transaction.isPayable();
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
        bindKindControls();
        bindRawNotification();
        bindSplitControls();

        renderCategoryChips();
        viewModel.activeTransactions.observe(getViewLifecycleOwner(), items -> {
            allTransactions.clear();
            if (items != null) allTransactions.addAll(items);
            detectInitialSplitKind();
            renderDebtOptions();
            renderDebtSummary();
            renderBillDetails();
            renderCategoryChips();
            renderPersonAndAccountSuggestions();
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
        dropdownCategory = view.findViewById(R.id.dropdownEditCategory);
        editAdvancedAmount = view.findViewById(R.id.editAdvancedAmount);
        editDebtParty = view.findViewById(R.id.editDebtParty);
        editReimbursement = view.findViewById(R.id.editReimbursement);
        editAccountFrom = view.findViewById(R.id.editAccountFrom);
        editAccountTo = view.findViewById(R.id.editAccountTo);
        inputAdvancedAmount = view.findViewById(R.id.inputAdvancedAmount);
        inputDebtParty = view.findViewById(R.id.inputDebtParty);
        inputReimbursement = view.findViewById(R.id.inputReimbursement);
        layoutAdvance = view.findViewById(R.id.layoutAdvance);
        layoutBill = view.findViewById(R.id.layoutBill);
        layoutInternal = view.findViewById(R.id.layoutInternalTransfer);
        kindGroup = view.findViewById(R.id.layoutTransactionKinds);
        kindDescription = view.findViewById(R.id.textTransactionKindDescription);
        editContent = view.findViewById(R.id.layoutEditTransactionContent);
        buttonRaw = view.findViewById(R.id.buttonRawNotification);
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

    private void bindKindControls() {
        AmountInputFormatter.attach(editAdvancedAmount);
        editAdvancedAmount.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                updateCategoryVisibility();
            }
        });
        if (transaction.advancedAmount > 0) {
            editAdvancedAmount.setText(MoneyFormat.group(transaction.advancedAmount));
        } else if (selectedKind == TransactionKind.RECEIVABLE_LOAN) {
            editAdvancedAmount.setText(MoneyFormat.group(transaction.amount));
        }
        editDebtParty.setText(transaction.debtParty);
        editAccountFrom.setText(transaction.accountFrom);
        editAccountTo.setText(transaction.accountTo);

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        if (transaction.type == TransactionType.EXPENSE) {
            addKindChip(inflater, TransactionKind.ORDINARY,
                R.string.tx_kind_personal_expense_title, R.string.tx_kind_personal_expense_description,
                R.drawable.ic_cat_wallet);
            addKindChip(inflater, TransactionKind.BILL_OR_ADVANCE,
                R.string.tx_kind_bill_title, R.string.tx_kind_bill_description,
                R.drawable.ic_cat_users);
            addKindChip(inflater, TransactionKind.RECEIVABLE_LOAN,
                R.string.tx_kind_loan_title, R.string.tx_kind_loan_description,
                R.drawable.ic_cat_hand_coins);
            addKindChip(inflater, TransactionKind.REPAYMENT,
                R.string.tx_kind_repayment_title, R.string.tx_kind_repayment_description,
                R.drawable.ic_cat_coins);
        } else {
            addKindChip(inflater, TransactionKind.ORDINARY,
                R.string.tx_kind_income_title, R.string.tx_kind_income_description,
                R.drawable.ic_income);
            addKindChip(inflater, TransactionKind.REPAYMENT,
                R.string.tx_kind_receive_repayment_title,
                R.string.tx_kind_receive_repayment_description, R.drawable.ic_cat_coins);
        }
        addKindChip(inflater, TransactionKind.INTERNAL_TRANSFER,
            R.string.tx_kind_transfer_title, R.string.tx_kind_transfer_description,
            R.drawable.ic_cat_arrow_left_right);
        selectKind(selectedKind, false, false);
    }

    private void addKindChip(LayoutInflater inflater, TransactionKind kind,
                             @StringRes int title, @StringRes int description, @DrawableRes int icon) {
        Chip chip = (Chip) inflater.inflate(R.layout.item_transaction_kind, kindGroup, false);
        chip.setId(View.generateViewId());
        chip.setText(title);
        chip.setTag(description);
        chip.setChipIconResource(icon);
        chip.setEnabled(!kindSelectionLocked);
        chip.setOnClickListener(v -> selectKind(kind, true, true));
        kindChips.put(kind, chip);
        kindGroup.addView(chip);
    }

    private void selectKind(TransactionKind kind, boolean userInitiated, boolean animate) {
        if (kind == null || !kindChips.containsKey(kind)
                || (userInitiated && kindSelectionLocked)) {
            return;
        }
        if (userInitiated) {
            kindTouched = true;
            if (kind == TransactionKind.RECEIVABLE_LOAN
                    && selectedKind != TransactionKind.RECEIVABLE_LOAN) {
                editAdvancedAmount.setText(MoneyFormat.group(transaction.amount));
                editAdvancedAmount.setSelection(editAdvancedAmount.length());
            }
        }
        selectedKind = kind;
        Chip selectedChip = kindChips.get(selectedKind);
        for (Map.Entry<TransactionKind, Chip> entry : kindChips.entrySet()) {
            entry.getValue().setChecked(entry.getKey() == selectedKind);
        }
        kindGroup.check(selectedChip.getId());
        kindDescription.setText((Integer) selectedChip.getTag());
        showSelectedKind(animate);
    }

    private void showSelectedKind(boolean animate) {
        if (animate) TransitionManager.beginDelayedTransition(editContent);
        boolean bill = selectedKind == TransactionKind.BILL_OR_ADVANCE;
        boolean loan = selectedKind == TransactionKind.RECEIVABLE_LOAN;
        boolean repayment = selectedKind == TransactionKind.REPAYMENT;
        boolean internal = selectedKind == TransactionKind.INTERNAL_TRANSFER;
        layoutAdvance.setVisibility(loan ? View.VISIBLE : View.GONE);
        layoutBill.setVisibility(bill && transaction.type == TransactionType.EXPENSE
            && !transaction.isSplitPart() && !transaction.isPayable() ? View.VISIBLE : View.GONE);
        inputReimbursement.setVisibility(repayment ? View.VISIBLE : View.GONE);
        requireView().findViewById(R.id.buttonAllocateRepayment).setVisibility(
            repayment ? View.VISIBLE : View.GONE);
        inputReimbursement.setHint(transaction.type == TransactionType.EXPENSE
            ? R.string.payable_reimbursement_hint : R.string.reimbursement_hint);
        layoutInternal.setVisibility(internal ? View.VISIBLE : View.GONE);

        requireView().findViewById(R.id.buttonSplitTransaction).setVisibility(
            selectedKind == TransactionKind.ORDINARY && !transaction.isSplitParent()
                && !transaction.isSplitPart() && !transaction.isPayable() ? View.VISIBLE : View.GONE);
        updateCategoryVisibility();

        renderDebtSummary();
        renderBillDetails();
        inputAdvancedAmount.setError(null);
        inputDebtParty.setError(null);
        inputReimbursement.setError(null);
        renderDebtOptions();
        renderSplitDetails();
    }

    /** Category is the owner's own part: hidden for debts, transfers, and fully shared bills. */
    private void updateCategoryVisibility() {
        if (getView() == null) return;
        boolean debtWithoutCategory = selectedKind == TransactionKind.RECEIVABLE_LOAN
            || selectedKind == TransactionKind.REPAYMENT
            || selectedKind == TransactionKind.INTERNAL_TRANSFER;
        boolean othersOweAll = selectedKind == TransactionKind.BILL_OR_ADVANCE
            && transaction.amount > 0 && transaction.advancedAmount >= transaction.amount;
        int visibility = transaction.isSplitParent() || debtWithoutCategory || othersOweAll
            ? View.GONE : View.VISIBLE;
        requireView().findViewById(R.id.dropdownEditCategoryLayout).setVisibility(visibility);
    }

    private void renderDebtSummary() {
        TextView summary = requireView().findViewById(R.id.textAdvanceSummary);
        boolean hasSummary = selectedKind == TransactionKind.RECEIVABLE_LOAN
            && transaction.advancedAmount > 0 && !transaction.debtParty.trim().isEmpty();
        summary.setVisibility(hasSummary ? View.VISIBLE : View.GONE);
        if (hasSummary) {
            summary.setText(getString(R.string.tx_kind_debt_summary,
                MoneyFormat.format(transaction.advancedAmount),
                MoneyFormat.format(FinanceCalculator.remainingDebt(transaction, allTransactions))));
        }
    }

    private void renderBillDetails() {
        if (getView() == null || layoutBill.getVisibility() != View.VISIBLE) return;
        LinearLayout people = requireView().findViewById(R.id.layoutBillSummaryPeople);
        View summaryCard = requireView().findViewById(R.id.cardBillSummary);
        View emptyState = requireView().findViewById(R.id.layoutBillEmpty);
        people.removeAllViews();

        List<MoneyTransaction> parts = SplitSupport.partsByParent(allTransactions).get(transaction.syncId);
        boolean hasBill = transaction.advancedAmount > 0 && !transaction.debtParty.trim().isEmpty();
        if (parts != null) {
            for (MoneyTransaction part : parts) {
                if (part.advancedAmount > 0 && !part.debtParty.trim().isEmpty()) {
                    hasBill = true;
                    break;
                }
            }
        }
        summaryCard.setVisibility(hasBill ? View.VISIBLE : View.GONE);
        emptyState.setVisibility(hasBill ? View.GONE : View.VISIBLE);
        if (!hasBill) return;

        long myShare = 0;
        if (parts != null && !parts.isEmpty()) {
            for (MoneyTransaction part : parts) {
                myShare += Math.max(0, part.amount - part.advancedAmount);
                if (part.advancedAmount > 0 && !part.debtParty.trim().isEmpty()) {
                    addBillPersonRow(people, part.debtParty, part.advancedAmount);
                }
            }
        } else {
            myShare = Math.max(0, transaction.amount - transaction.advancedAmount);
            addBillPersonRow(people, transaction.debtParty, transaction.advancedAmount);
        }
        ((TextView) requireView().findViewById(R.id.textBillMyShare)).setText(
            getString(R.string.tx_kind_bill_my_share, MoneyFormat.format(myShare)));
    }

    private void addBillPersonRow(LinearLayout container, String person, long amount) {
        TextView row = new TextView(requireContext());
        row.setText(getString(R.string.tx_kind_bill_person_summary,
            person.trim().isEmpty() ? getString(R.string.debt_unknown_party) : person.trim(),
            MoneyFormat.format(amount)));
        row.setTextAppearance(R.style.TextAppearance_FinMana_Body);
        row.setTextColor(MaterialColors.getColor(row,
            com.google.android.material.R.attr.colorOnSurfaceVariant));
        row.setPadding(0, 0, 0, 8);
        container.addView(row);
    }

    private void bindSplitControls() {
        requireView().findViewById(R.id.buttonShareBill).setOnClickListener(v -> openShareBill());
        requireView().findViewById(R.id.buttonEditShareBill).setOnClickListener(v -> openShareBill());
        requireView().findViewById(R.id.buttonSplitTransaction).setOnClickListener(v -> {
            if (hasRepaymentLinks()) {
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.split_linked_debt_title)
                    .setMessage(R.string.split_linked_debt_edit_message)
                    .setPositiveButton(R.string.action_continue, (d, w) -> openSplitEditor(true))
                    .setNegativeButton(R.string.action_cancel, null)
                    .show();
            } else {
                openSplitEditor();
            }
        });
        requireView().findViewById(R.id.buttonEditSplitDetails).setOnClickListener(v -> openSplitEditor());
        if (transaction.isSplitParent()) {
            ((TextInputLayout) requireView().findViewById(R.id.inputEditNote)).setHint(
                R.string.split_shared_note);
        }
        renderSplitDetails();
    }

    private void openShareBill() {
        startActivity(new android.content.Intent(requireContext(), ShareBillActivity.class)
            .putExtra(ShareBillActivity.EXTRA_TRANSACTION_ID, transaction.id));
        dismiss();
    }

    private void detectInitialSplitKind() {
        if (kindTouched || !transaction.isSplitParent()
                || selectedKind == TransactionKind.BILL_OR_ADVANCE) {
            return;
        }
        List<MoneyTransaction> parts = SplitSupport.partsByParent(allTransactions).get(transaction.syncId);
        if (parts == null) return;
        for (MoneyTransaction part : parts) {
            if (part.advancedAmount > 0) {
                selectKind(TransactionKind.BILL_OR_ADVANCE, false, false);
                return;
            }
        }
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
            if (selectedKind == TransactionKind.BILL_OR_ADVANCE && part.isAdvance()) {
                String person = part.debtParty.trim().isEmpty()
                    ? getString(R.string.debt_unknown_party) : part.debtParty.trim();
                row.setText(getString(R.string.tx_kind_bill_part_summary, person,
                    MoneyFormat.format(part.amount), DisplayLabels.category(requireContext(), part.category),
                    note));
            } else {
                row.setText(getString(R.string.split_part_summary,
                    DisplayLabels.category(requireContext(), part.category), note,
                    MoneyFormat.format(part.amount)));
            }
            row.setTextAppearance(R.style.TextAppearance_FinMana_Body);
            row.setTextColor(MaterialColors.getColor(row,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
            row.setPadding(0, 8, 0, 8);
            container.addView(row);
        }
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

    private void renderCategoryChips() {
        if (transaction.isSplitParent() || dropdownCategory == null || getContext() == null) return;
        Set<String> names = new LinkedHashSet<>();
        for (MoneyTransaction item : allTransactions) {
            if (item.type == transaction.type && item.category != null && !item.category.trim().isEmpty()
                    && !MoneyTransaction.SPLIT_CATEGORY.equals(item.category)) {
                names.add(item.category);
            }
        }
        for (Category category : categories) {
            if (transaction.type.name().equals(category.typeStr)) names.add(category.name);
        }
        CategoryDropdown.bind(dropdownCategory, transaction.type, names, selectedCategory,
            name -> selectedCategory = name);
    }

    private void renderPersonAndAccountSuggestions() {
        if (getContext() == null) return;
        editDebtParty.setAdapter(new ArrayAdapter<>(requireContext(),
            android.R.layout.simple_dropdown_item_1line,
            DebtNames.recentSuggestions(allTransactions, 50)));
        Set<String> accounts = new LinkedHashSet<>();
        for (MoneyTransaction item : allTransactions) {
            if (!item.accountFrom.trim().isEmpty()) accounts.add(item.accountFrom.trim());
            if (!item.accountTo.trim().isEmpty()) accounts.add(item.accountTo.trim());
        }
        ArrayAdapter<String> accountAdapter = new ArrayAdapter<>(requireContext(),
            android.R.layout.simple_dropdown_item_1line, new ArrayList<>(accounts));
        editAccountFrom.setAdapter(accountAdapter);
        editAccountTo.setAdapter(accountAdapter);
    }

    private void renderDebtOptions() {
        if (editReimbursement == null || getContext() == null) return;
        debtOptions.clear();
        debtOptions.putAll(DebtOptionsHelper.bind(requireContext(), editReimbursement,
            allTransactions, transaction.reimbursementForSyncId,
            selectedKind == TransactionKind.REPAYMENT && transaction.type == TransactionType.EXPENSE));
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
                for (int i = 0; i < checked.length; i++) {
                    if (checked[i]) selected.add(open.get(i).syncId);
                }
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
        if (!validateSelection()) return;
        String note = editNote.getText() == null ? "" : editNote.getText().toString();
        TransactionKindMapper.Fields fields = new TransactionKindMapper.Fields();
        fields.category = selectedCategory == null || selectedCategory.trim().isEmpty()
            ? "Chưa phân loại" : selectedCategory.trim();
        fields.advancedAmount = AmountInputFormatter.parse(editAdvancedAmount.getText() == null
            ? "" : editAdvancedAmount.getText().toString());
        fields.debtParty = editDebtParty.getText() == null ? "" : editDebtParty.getText().toString();
        if (editReimbursement.getText() != null) {
            fields.reimbursementForSyncId = debtOptions.getOrDefault(
                editReimbursement.getText().toString(), "");
        }
        fields.accountFrom = editAccountFrom.getText() == null ? "" : editAccountFrom.getText().toString();
        fields.accountTo = editAccountTo.getText() == null ? "" : editAccountTo.getText().toString();
        TransactionKindMapper.apply(selectedKind, fields, transaction);
        viewModel.updateFinancialDetails(transaction, note, transaction.category,
            transaction.advancedAmount, transaction.debtParty, transaction.reimbursementForSyncId,
            transaction.internalTransfer, transaction.accountFrom, transaction.accountTo);
        dismiss();
    }

    private boolean validateSelection() {
        inputAdvancedAmount.setError(null);
        inputDebtParty.setError(null);
        inputReimbursement.setError(null);
        if (kindSelectionLocked) return true;
        if (selectedKind == TransactionKind.RECEIVABLE_LOAN) {
            long amount = AmountInputFormatter.parse(editAdvancedAmount.getText() == null
                ? "" : editAdvancedAmount.getText().toString());
            String person = editDebtParty.getText() == null ? "" : editDebtParty.getText().toString().trim();
            if (amount <= 0) {
                inputAdvancedAmount.setError(getString(R.string.tx_kind_amount_required));
            } else if (amount > transaction.amount) {
                inputAdvancedAmount.setError(getString(R.string.tx_kind_amount_exceeds));
            }
            if (person.isEmpty()) inputDebtParty.setError(getString(R.string.tx_kind_person_required));
            if (amount <= 0 || amount > transaction.amount || person.isEmpty()) return false;
        }
        if (selectedKind == TransactionKind.REPAYMENT) {
            String selectedLabel = editReimbursement.getText() == null
                ? "" : editReimbursement.getText().toString();
            if (!debtOptions.containsKey(selectedLabel)) {
                inputReimbursement.setError(getString(R.string.tx_kind_repayment_required));
                return false;
            }
        }
        return true;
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
                // Only Cancel, Back or a tap outside close the sheet: a fast scroll back to the
                // top must never drag it away with unsaved edits.
                behavior.setDraggable(false);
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
