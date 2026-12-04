package com.finmana.app;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.finmana.app.data.Category;
import com.finmana.app.data.DebtNames;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.RepaymentAllocator;
import com.finmana.app.data.TransactionQuery;
import com.finmana.app.data.TransactionType;
import com.finmana.app.data.v2.DebtEntity;
import com.finmana.app.data.v2.DebtPaymentEntity;
import com.finmana.app.data.v2.FinanceCalculatorV2;
import com.finmana.app.data.v2.ModelV2Snapshot;
import com.finmana.app.data.v2.PersonEntity;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Person-oriented list of open receivables and payables with reviewed repayments. */
public class DebtListActivity extends AppCompatActivity {
    private static final String STATE_PAYABLE = "payable";
    private static final String STATE_EXPANDED = "expanded";
    private static final String UNCATEGORIZED = "Chưa phân loại";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<MoneyTransaction> allTransactions = new ArrayList<>();
    private final List<Category> categories = new ArrayList<>();
    private final Set<String> expandedPeople = new HashSet<>();
    private FinManaApplication app;
    private MainViewModel viewModel;
    private LinearLayout peopleContainer;
    private TextView emptyText;
    private MaterialButton addPayableButton;
    private DebtUiModel model;
    private int modelLoadGeneration;
    private boolean payableTab;
    private boolean settlementInProgress;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        setTheme(ThemeHelper.getThemeResId(this));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_debt_list);
        app = (FinManaApplication) getApplication();

        if (savedInstanceState != null) {
            payableTab = savedInstanceState.getBoolean(STATE_PAYABLE, false);
            List<String> expanded = savedInstanceState.getStringArrayList(STATE_EXPANDED);
            if (expanded != null) expandedPeople.addAll(expanded);
        }
        bindViews();
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);
        viewModel.activeTransactions.observe(this, transactions -> {
            allTransactions.clear();
            if (transactions != null) allTransactions.addAll(transactions);
            loadModel();
        });
        viewModel.categories.observe(this, loaded -> {
            categories.clear();
            if (loaded != null) categories.addAll(loaded);
        });
        getSupportFragmentManager().setFragmentResultListener("person_changed", this,
            (requestKey, result) -> loadModel());
    }

    private void bindViews() {
        MaterialToolbar toolbar = findViewById(R.id.toolbarDebtList);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        peopleContainer = findViewById(R.id.layoutDebtPeople);
        emptyText = findViewById(R.id.textDebtEmpty);
        addPayableButton = findViewById(R.id.buttonDebtAddPayable);
        addPayableButton.setOnClickListener(v -> showAddPayableDialog());

        MaterialButtonToggleGroup direction = findViewById(R.id.toggleDebtDirection);
        direction.check(payableTab ? R.id.buttonDebtPayable : R.id.buttonDebtReceivable);
        direction.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            payableTab = checkedId == R.id.buttonDebtPayable;
            render();
        });

        View root = findViewById(R.id.debtListRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(view.getPaddingLeft(), bars.top, view.getPaddingRight(),
                Math.max(bars.bottom, ime.bottom));
            return windowInsets;
        });
    }

    private void loadModel() {
        final int generation = ++modelLoadGeneration;
        final List<MoneyTransaction> transactions = new ArrayList<>(allTransactions);
        final String unknownName = getString(R.string.debt_unknown_party);
        executor.execute(() -> {
            try {
                ModelV2Snapshot snapshot = app.getRepository().loadModelV2();
                FinanceCalculatorV2 calculator = app.getRepository().modelV2Calculator(snapshot);
                DebtUiModel loaded = new DebtUiModel(snapshot, calculator, transactions, unknownName);
                runOnUiThread(() -> {
                    if (generation != modelLoadGeneration || isFinishing() || isDestroyed()) return;
                    model = loaded;
                    render();
                });
            } catch (RuntimeException error) {
                android.util.Log.w("FinMana-DebtList", "Unable to load model v2", error);
            }
        });
    }

    private void render() {
        if (peopleContainer == null) return;
        addPayableButton.setVisibility(payableTab ? View.VISIBLE : View.GONE);
        List<PersonGroup> groups = model == null ? Collections.emptyList() : model.groups(payableTab);
        peopleContainer.removeAllViews();
        emptyText.setText(payableTab ? R.string.debt_no_payables : R.string.debt_no_receivables);
        emptyText.setVisibility(groups.isEmpty() ? View.VISIBLE : View.GONE);

        LayoutInflater inflater = LayoutInflater.from(this);
        for (PersonGroup group : groups) {
            View row = inflater.inflate(R.layout.item_debt_person, peopleContainer, false);
            bindPersonRow(row, group);
            peopleContainer.addView(row);
        }
    }

    private static List<PersonGroup> buildGroups(ModelV2Snapshot snapshot,
                                                  FinanceCalculatorV2 calculator,
                                                  String direction, String unknownName) {
        Map<String, PersonEntity> peopleById = new HashMap<>();
        for (PersonEntity person : snapshot.people) {
            if (person != null) peopleById.put(text(person.syncId), person);
        }
        Map<String, PersonGroup> byPerson = new LinkedHashMap<>();
        for (DebtEntity debt : snapshot.debts) {
            if (debt == null || debt.deleted || !direction.equals(debt.direction)) continue;
            long remaining = calculator.remaining(debt.syncId);
            if (remaining <= 0) continue;
            String key = text(debt.personSyncId);
            PersonGroup group = byPerson.get(key);
            if (group == null) {
                group = new PersonGroup(key, peopleById.get(key), unknownName);
                byPerson.put(key, group);
            }
            group.debts.add(debt);
            group.totalRemaining = saturatedAdd(group.totalRemaining, remaining);
            group.oldestOccurredAt = Math.min(group.oldestOccurredAt, debt.createdAt);
            group.latestOccurredAt = Math.max(group.latestOccurredAt, debt.createdAt);
        }
        List<PersonGroup> result = new ArrayList<>(byPerson.values());
        for (PersonGroup group : result) {
            group.debts.sort(Comparator.comparingLong((DebtEntity debt) -> debt.createdAt).reversed());
        }
        result.sort(Comparator.comparingLong((PersonGroup group) -> group.latestOccurredAt).reversed());
        return result;
    }

    private void bindPersonRow(View row, PersonGroup group) {
        TextView name = row.findViewById(R.id.textDebtPersonName);
        TextView summary = row.findViewById(R.id.textDebtPersonSummary);
        LinearLayout details = row.findViewById(R.id.layoutDebtPersonDetails);
        name.setText(group.displayName);
        String amountSummary = getString(payableTab
            ? R.string.debt_i_owe_amount : R.string.debt_owed_amount,
            MoneyFormat.format(group.totalRemaining));
        int summaryResource = onlyReceivableLoans(group)
            ? R.string.tx_kind_person_loans_summary : R.string.debt_person_summary;
        summary.setText(getString(summaryResource, amountSummary,
            group.debts.size(), formatDate(group.oldestOccurredAt)));

        row.findViewById(R.id.layoutDebtPersonIdentity).setOnClickListener(v -> {
            TransactionQuery query = TransactionQuery.allTime().withDebtPerson(group.displayName);
            FilteredTransactionsSheet.newInstance(query, group.displayName)
                .show(getSupportFragmentManager(), "filtered_transactions");
        });

        boolean expanded = expandedPeople.contains(group.key);
        details.setVisibility(expanded ? View.VISIBLE : View.GONE);
        if (expanded) populateDetails(details, group);
        row.findViewById(R.id.layoutDebtPersonHeader).setOnClickListener(v -> {
            boolean show = details.getVisibility() != View.VISIBLE;
            details.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) {
                expandedPeople.add(group.key);
                populateDetails(details, group);
            } else {
                expandedPeople.remove(group.key);
            }
        });
        row.findViewById(R.id.buttonDebtEditPerson).setOnClickListener(v ->
            PersonEditSheet.newInstance(group.key).show(getSupportFragmentManager(), "person_edit"));
        row.findViewById(R.id.buttonDebtMarkPaid).setOnClickListener(v -> showSettlementOptions(group));
        View remind = row.findViewById(R.id.buttonDebtRemind);
        // Reminding is only meaningful for money other people owe me.
        remind.setVisibility(payableTab ? View.GONE : View.VISIBLE);
        remind.setOnClickListener(v -> sendReminder(group));
    }

    private static boolean onlyReceivableLoans(PersonGroup group) {
        if (group.debts.isEmpty()) return false;
        for (DebtEntity debt : group.debts) {
            if (!DebtEntity.DIRECTION_THEY_OWE.equals(debt.direction)
                    || !DebtEntity.KIND_LOAN.equals(debt.kind)) {
                return false;
            }
        }
        return true;
    }

    private void populateDetails(LinearLayout container, PersonGroup group) {
        container.removeAllViews();
        DebtUiModel current = model;
        if (current == null) return;
        for (DebtEntity debt : group.debts) {
            MoneyTransaction source = current.sourceFor(debt);
            LinearLayout bill = new LinearLayout(this);
            bill.setOrientation(LinearLayout.VERTICAL);
            bill.setLayoutParams(verticalParams(16));
            container.addView(bill);

            boolean receivableLoan = DebtEntity.DIRECTION_THEY_OWE.equals(debt.direction)
                && DebtEntity.KIND_LOAN.equals(debt.kind);
            String detailSummary = receivableLoan
                ? getString(R.string.tx_kind_debt_detail,
                    getString(R.string.tx_kind_loan_title),
                    formatDate(debt.createdAt), displayNote(debt.note))
                : getString(R.string.debt_bill_summary,
                    formatDate(debt.createdAt), displayNote(debt.note));
            addDetailText(bill, detailSummary, R.style.TextAppearance_FinMana_Title, 0);
            addDetailText(bill, getString(R.string.debt_owed_amount,
                MoneyFormat.format(debt.principal)), R.style.TextAppearance_FinMana_Body, 4);
            addDetailText(bill, getString(R.string.debt_repayment_summary,
                MoneyFormat.format(current.repaidAmount(debt.syncId)),
                MoneyFormat.format(current.calculator.remaining(debt.syncId))),
                R.style.TextAppearance_FinMana_BodySmall, 4);

            if (canResplit(source)) {
                MaterialButton resplit = new MaterialButton(this);
                resplit.setText(R.string.share_bill_resplit);
                resplit.setLayoutParams(verticalParams(4));
                resplit.setOnClickListener(v -> {
                    Intent intent = new Intent(this, ShareBillActivity.class);
                    intent.putExtra(ShareBillActivity.EXTRA_TRANSACTION_ID, source.id);
                    startActivity(intent);
                });
                bill.addView(resplit);
            }
            addRepaymentRows(bill, debt, current);
        }
    }

    private boolean canResplit(MoneyTransaction source) {
        return source != null && !payableTab && source.type == TransactionType.EXPENSE
            && source.isAdvance() && !MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN.equals(source.debtKind)
            && !source.isSplitParent() && !source.isSplitPart();
    }

    private void addRepaymentRows(LinearLayout bill, DebtEntity debt, DebtUiModel current) {
        List<DebtPaymentEntity> repayments = new ArrayList<>();
        List<DebtPaymentEntity> indexed = current.paymentsByDebt.get(text(debt.syncId));
        if (indexed != null) repayments.addAll(indexed);
        repayments.sort(Comparator.comparingLong((DebtPaymentEntity payment) -> payment.paidAt)
            .reversed().thenComparing(payment -> text(payment.syncId)));
        if (repayments.isEmpty()) {
            addDetailText(bill, getString(R.string.debt_no_details),
                R.style.TextAppearance_FinMana_BodySmall, 8);
            return;
        }
        addDetailText(bill, getString(R.string.debt_repayments),
            R.style.TextAppearance_FinMana_Label, 12);
        for (DebtPaymentEntity repayment : repayments) {
            String description = repayment.transactionSyncId == null
                ? getString(R.string.debt_payment_cash) : displayNote(repayment.note);
            String summary = getString(R.string.debt_bill_summary,
                formatDate(repayment.paidAt), description);
            addDetailText(bill, summary + "\n" + MoneyFormat.format(repayment.amount),
                R.style.TextAppearance_FinMana_BodySmall, 6);
        }
    }

    private void addDetailText(LinearLayout parent, CharSequence text, int appearance, int topDp) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextAppearance(appearance);
        view.setLayoutParams(verticalParams(topDp));
        parent.addView(view);
    }

    private LinearLayout.LayoutParams verticalParams(int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(topDp);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showSettlementOptions(PersonGroup group) {
        if (settlementInProgress) return;
        if (payableTab) {
            recordManualRepayment(group);
            return;
        }
        String[] options = {
            getString(R.string.debt_link_income),
            getString(R.string.debt_settle_cash)
        };
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.debt_mark_paid)
            .setItems(options, (dialog, which) -> {
                if (which == 0) showIncomePicker(group);
                else recordManualRepayment(group);
            })
            .show();
    }

    private void showIncomePicker(PersonGroup group) {
        List<MoneyTransaction> incomes = new ArrayList<>();
        for (MoneyTransaction transaction : allTransactions) {
            if (isUnlinkedIncome(transaction)) incomes.add(transaction);
        }
        incomes.sort(Comparator.comparingLong((MoneyTransaction tx) -> tx.occurredAt).reversed());
        if (incomes.size() > 50) incomes = new ArrayList<>(incomes.subList(0, 50));
        if (incomes.isEmpty()) {
            Toast.makeText(this, R.string.debt_no_unlinked_income, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[incomes.size()];
        for (int i = 0; i < incomes.size(); i++) {
            MoneyTransaction income = incomes.get(i);
            labels[i] = getString(R.string.debt_bill_summary, formatDate(income.occurredAt),
                displayNote(income.note)) + "\n" + MoneyFormat.format(income.amount);
        }
        final List<MoneyTransaction> choices = incomes;
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.debt_link_income)
            .setItems(labels, (dialog, which) -> linkIncome(group, choices.get(which).id))
            .show();
    }

    private boolean isUnlinkedIncome(MoneyTransaction transaction) {
        return transaction != null && !transaction.deleted && transaction.type == TransactionType.INCOME
            && transaction.amount > 0 && transaction.reimbursementForSyncId.isEmpty()
            && !transaction.internalTransfer && !transaction.isPayable() && !transaction.isRefund()
            && !transaction.isSplitPart() && !transaction.isSplitParent();
    }

    private void linkIncome(PersonGroup group, long transactionId) {
        if (settlementInProgress) return;
        settlementInProgress = true;
        executor.execute(() -> {
            try {
                MoneyTransaction income = app.getRepository().getById(transactionId);
                if (!isUnlinkedIncome(income)) throw new IllegalStateException("Income is no longer available");
                List<RepaymentAllocator.OpenDebt> debts = freshPersonDebts(
                    TransactionType.INCOME, group.key);
                RepaymentAllocator.Result result = RepaymentAllocator.allocate(
                    TransactionType.INCOME, income.amount, debts);
                if (result.allocations.isEmpty()) throw new IllegalStateException("No open debts");
                app.getRepository().applyRepayment(income.id, result);
                finishSettlement(R.string.debt_saved);
            } catch (Exception e) {
                finishSettlement(R.string.repayment_apply_error);
            }
        });
    }

    private void recordManualRepayment(PersonGroup group) {
        if (settlementInProgress) return;
        settlementInProgress = true;
        TransactionType type = payableTab ? TransactionType.EXPENSE : TransactionType.INCOME;
        String note = getString(payableTab ? R.string.debt_cash_note : R.string.debt_receivable_cash_note,
            group.displayName);
        long occurredAt = System.currentTimeMillis();
        executor.execute(() -> {
            try {
                List<RepaymentAllocator.OpenDebt> debts = freshPersonDebts(type, group.key);
                long total = 0;
                for (RepaymentAllocator.OpenDebt debt : debts) {
                    total = saturatedAdd(total, debt.remainingAmount);
                }
                if (total <= 0) throw new IllegalStateException("No open debts");
                RepaymentAllocator.Result result = RepaymentAllocator.allocate(type, total, debts);
                if (result.allocations.isEmpty()) throw new IllegalStateException("No open debts");
                long id = app.getRepository().insertManual(total, type,
                    DisplayLabels.PURPOSE_PAYABLE_REPAYMENT, note, occurredAt);
                if (id == -1) throw new IllegalStateException("Could not insert repayment");
                app.getRepository().applyRepayment(id, result);
                finishSettlement(R.string.debt_saved);
            } catch (Exception e) {
                finishSettlement(R.string.repayment_apply_error);
            }
        });
    }

    private List<RepaymentAllocator.OpenDebt> freshPersonDebts(TransactionType type,
                                                                String personSyncId) {
        ModelV2Snapshot snapshot = app.getRepository().loadModelV2();
        FinanceCalculatorV2 calculator = app.getRepository().modelV2Calculator(snapshot);
        String direction = type == TransactionType.INCOME
            ? DebtEntity.DIRECTION_THEY_OWE : DebtEntity.DIRECTION_I_OWE;
        Set<String> selectedLegacyIds = new HashSet<>();
        for (DebtEntity debt : snapshot.debts) {
            if (debt != null && !debt.deleted && direction.equals(debt.direction)
                    && personSyncId.equals(text(debt.personSyncId))
                    && calculator.remaining(debt.syncId) > 0) {
                selectedLegacyIds.add(legacySourceSyncId(debt));
            }
        }
        List<MoneyTransaction> fresh = app.getDatabase().transactionDao().getActiveList();
        List<RepaymentAllocator.OpenDebt> result = new ArrayList<>();
        for (RepaymentAllocator.OpenDebt debt : RepaymentAllocator.openDebts(type, fresh)) {
            if (debt.source != null && selectedLegacyIds.contains(debt.source.syncId)) result.add(debt);
        }
        return result;
    }

    private void finishSettlement(int messageResource) {
        runOnUiThread(() -> {
            settlementInProgress = false;
            if (isFinishing() || isDestroyed()) return;
            Toast.makeText(this, messageResource, Toast.LENGTH_SHORT).show();
            loadModel();
        });
    }

    private void sendReminder(PersonGroup group) {
        StringBuilder bills = new StringBuilder();
        for (DebtEntity debt : group.debts) {
            if (bills.length() > 0) bills.append('\n');
            bills.append(getString(R.string.debt_bill_summary, formatDate(debt.createdAt),
                displayNote(debt.note)));
        }
        String text = getString(R.string.debt_reminder_text,
            MoneyFormat.format(group.totalRemaining), bills.toString());
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, getString(R.string.debt_reminder_chooser)));
    }

    private void showAddPayableDialog() {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_debt_payable, null);
        TextInputLayout personLayout = content.findViewById(R.id.inputDebtPerson);
        TextInputLayout amountLayout = content.findViewById(R.id.inputDebtAmount);
        TextInputLayout categoryLayout = content.findViewById(R.id.inputDebtCategory);
        MaterialAutoCompleteTextView person = content.findViewById(R.id.editDebtPerson);
        TextInputEditText amount = content.findViewById(R.id.editDebtAmount);
        TextInputEditText date = content.findViewById(R.id.editDebtDate);
        TextInputEditText note = content.findViewById(R.id.editDebtNote);
        MaterialAutoCompleteTextView category = content.findViewById(R.id.editDebtCategory);
        MaterialButtonToggleGroup kind = content.findViewById(R.id.toggleDebtKind);

        person.setAdapter(new android.widget.ArrayAdapter<>(this,
            android.R.layout.simple_dropdown_item_1line,
            DebtNames.recentSuggestions(allTransactions, 50)));
        AmountInputFormatter.attach(amount);

        Calendar occurredAt = Calendar.getInstance();
        date.setText(formatDate(occurredAt.getTimeInMillis()));
        date.setOnClickListener(v -> new DatePickerDialog(this, (picker, year, month, day) -> {
            occurredAt.set(Calendar.YEAR, year);
            occurredAt.set(Calendar.MONTH, month);
            occurredAt.set(Calendar.DAY_OF_MONTH, day);
            date.setText(formatDate(occurredAt.getTimeInMillis()));
        }, occurredAt.get(Calendar.YEAR), occurredAt.get(Calendar.MONTH),
            occurredAt.get(Calendar.DAY_OF_MONTH)).show());

        List<String> categoryNames = expenseCategoryNames();
        List<String> categoryLabels = new ArrayList<>();
        for (String name : categoryNames) categoryLabels.add(DisplayLabels.category(this, name));
        String[] selectedCategory = {categoryNames.get(0)};
        category.setAdapter(new NonFilteringArrayAdapter<>(this,
            android.R.layout.simple_dropdown_item_1line, categoryLabels));
        category.setText(DisplayLabels.category(this, selectedCategory[0]), false);
        category.setOnItemClickListener((parent, view, position, id) ->
            selectedCategory[0] = categoryNames.get(position));

        boolean[] loan = {false};
        kind.check(R.id.buttonDebtPaidForMe);
        kind.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            loan[0] = checkedId == R.id.buttonDebtLoan;
            categoryLayout.setVisibility(loan[0] ? View.GONE : View.VISIBLE);
        });

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.debt_payable_title)
            .setView(content)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save, null)
            .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = DebtNames.displayName(person.getText() == null ? "" : person.getText().toString());
            long value = AmountInputFormatter.parse(amount.getText() == null ? "" : amount.getText().toString());
            personLayout.setError(name.isEmpty() ? getString(R.string.debt_person_required) : null);
            amountLayout.setError(value <= 0 ? getString(R.string.debt_amount_required) : null);
            if (name.isEmpty() || value <= 0) return;

            String debtKind = loan[0] ? MoneyTransaction.DEBT_KIND_PAYABLE_LOAN
                : MoneyTransaction.DEBT_KIND_PAYABLE_PAID_FOR_ME;
            String noteValue = note.getText() == null ? "" : note.getText().toString();
            occurredAt.set(Calendar.SECOND, 0);
            occurredAt.set(Calendar.MILLISECOND, 0);
            long time = occurredAt.getTimeInMillis();
            String categoryValue = selectedCategory[0];
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            executor.execute(() -> {
                try {
                    long id = app.getRepository().insertPayable(value, name, noteValue, time,
                        categoryValue, debtKind);
                    if (id == -1) throw new IllegalStateException("Could not insert payable");
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        Toast.makeText(this, R.string.debt_payable_saved, Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        // No dedicated payable-save error string exists; use the existing save error.
                        Toast.makeText(this, R.string.share_bill_save_error, Toast.LENGTH_SHORT).show();
                    });
                }
            });
        });
    }

    private List<String> expenseCategoryNames() {
        Set<String> names = new LinkedHashSet<>();
        names.add(UNCATEGORIZED);
        for (Category item : categories) {
            if (TransactionType.EXPENSE.name().equals(item.typeStr)) names.add(item.name);
        }
        for (MoneyTransaction transaction : allTransactions) {
            if (transaction.type == TransactionType.EXPENSE && !transaction.category.trim().isEmpty()
                    && !MoneyTransaction.SPLIT_CATEGORY.equals(transaction.category)) {
                names.add(transaction.category);
            }
        }
        return new ArrayList<>(names);
    }

    private String displayNote(String note) {
        return note == null || note.trim().isEmpty() ? getString(R.string.note_missing) : note.trim();
    }

    private String formatDate(long occurredAt) {
        return new SimpleDateFormat(getString(R.string.debt_date_format), Locale.getDefault())
            .format(new Date(occurredAt));
    }

    private static long saturatedAdd(long first, long second) {
        try {
            return Math.addExact(first, second);
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }

    private static String legacySourceSyncId(DebtEntity debt) {
        String splitId = text(debt.splitSyncId);
        return splitId.startsWith("sp-") && splitId.length() > 3
            ? splitId.substring(3) : text(debt.originTransactionSyncId);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static final class DebtUiModel {
        final FinanceCalculatorV2 calculator;
        final List<PersonGroup> receivableGroups;
        final List<PersonGroup> payableGroups;
        final Map<String, MoneyTransaction> transactionsById = new HashMap<>();
        final Map<String, List<DebtPaymentEntity>> paymentsByDebt = new HashMap<>();
        final Map<String, Long> repaidByDebt = new HashMap<>();

        DebtUiModel(ModelV2Snapshot snapshot, FinanceCalculatorV2 calculator,
                    List<MoneyTransaction> transactions, String unknownName) {
            this.calculator = calculator;
            receivableGroups = buildGroups(snapshot, calculator,
                DebtEntity.DIRECTION_THEY_OWE, unknownName);
            payableGroups = buildGroups(snapshot, calculator, DebtEntity.DIRECTION_I_OWE, unknownName);
            for (MoneyTransaction transaction : transactions) {
                if (transaction != null) transactionsById.put(text(transaction.syncId), transaction);
            }
            for (DebtPaymentEntity payment : snapshot.payments) {
                if (payment == null) continue;
                String debtId = text(payment.debtSyncId);
                paymentsByDebt.computeIfAbsent(debtId, ignored -> new ArrayList<>()).add(payment);
                repaidByDebt.merge(debtId, payment.amount, Long::sum);
            }
        }

        List<PersonGroup> groups(boolean payable) {
            return payable ? payableGroups : receivableGroups;
        }

        long repaidAmount(String debtSyncId) {
            return repaidByDebt.getOrDefault(text(debtSyncId), 0L);
        }

        MoneyTransaction sourceFor(DebtEntity debt) {
            return transactionsById.get(legacySourceSyncId(debt));
        }
    }

    private static final class PersonGroup {
        final String key;
        final List<DebtEntity> debts = new ArrayList<>();
        final String displayName;
        long totalRemaining;
        long latestOccurredAt = Long.MIN_VALUE;
        long oldestOccurredAt = Long.MAX_VALUE;

        PersonGroup(String key, PersonEntity person, String unknownName) {
            this.key = key;
            String personName = person == null ? "" : text(person.displayName).trim();
            displayName = personName.isEmpty() ? unknownName : personName;
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_PAYABLE, payableTab);
        outState.putStringArrayList(STATE_EXPANDED, new ArrayList<>(expandedPeople));
    }

    @Override
    protected void onDestroy() {
        modelLoadGeneration++;
        executor.shutdownNow();
        super.onDestroy();
    }
}
