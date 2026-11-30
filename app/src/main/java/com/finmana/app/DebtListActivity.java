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
import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.RepaymentAllocator;
import com.finmana.app.data.TransactionType;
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
import java.util.Comparator;
import java.util.Date;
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
            render();
        });
        viewModel.categories.observe(this, loaded -> {
            categories.clear();
            if (loaded != null) categories.addAll(loaded);
        });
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

    private void render() {
        if (peopleContainer == null) return;
        addPayableButton.setVisibility(payableTab ? View.VISIBLE : View.GONE);
        TransactionType repaymentType = payableTab ? TransactionType.EXPENSE : TransactionType.INCOME;
        List<PersonGroup> groups = buildGroups(
            RepaymentAllocator.openDebts(repaymentType, allTransactions));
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

    private List<PersonGroup> buildGroups(List<RepaymentAllocator.OpenDebt> openDebts) {
        Map<String, PersonGroup> byName = new LinkedHashMap<>();
        for (RepaymentAllocator.OpenDebt debt : openDebts) {
            if (debt.source == null) continue;
            String key = DebtNames.normalize(debt.counterparty);
            PersonGroup group = byName.get(key);
            if (group == null) {
                group = new PersonGroup(key);
                byName.put(key, group);
            }
            group.debts.add(debt);
            group.totalRemaining = saturatedAdd(group.totalRemaining, debt.remainingAmount);
            group.oldestOccurredAt = Math.min(group.oldestOccurredAt, debt.occurredAt);
            if (debt.occurredAt >= group.latestOccurredAt) {
                group.latestOccurredAt = debt.occurredAt;
                String displayName = DebtNames.displayName(debt.counterparty);
                group.displayName = displayName.isEmpty()
                    ? getString(R.string.debt_unknown_party) : displayName;
            }
        }
        List<PersonGroup> result = new ArrayList<>(byName.values());
        for (PersonGroup group : result) {
            group.debts.sort(Comparator.comparingLong(
                (RepaymentAllocator.OpenDebt debt) -> debt.occurredAt).reversed());
        }
        result.sort(Comparator.comparingLong((PersonGroup group) -> group.latestOccurredAt).reversed());
        return result;
    }

    private void bindPersonRow(View row, PersonGroup group) {
        TextView name = row.findViewById(R.id.textDebtPersonName);
        TextView summary = row.findViewById(R.id.textDebtPersonSummary);
        LinearLayout details = row.findViewById(R.id.layoutDebtPersonDetails);
        name.setText(group.displayName);
        summary.setText(getString(R.string.debt_person_summary,
            getString(payableTab ? R.string.debt_i_owe_amount : R.string.debt_owed_amount,
                MoneyFormat.format(group.totalRemaining)),
            group.debts.size(), formatDate(group.oldestOccurredAt)));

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
        row.findViewById(R.id.buttonDebtMarkPaid).setOnClickListener(v -> showSettlementOptions(group));
        View remind = row.findViewById(R.id.buttonDebtRemind);
        // Reminding is only meaningful for money other people owe me.
        remind.setVisibility(payableTab ? View.GONE : View.VISIBLE);
        remind.setOnClickListener(v -> sendReminder(group));
    }

    private void populateDetails(LinearLayout container, PersonGroup group) {
        container.removeAllViews();
        for (RepaymentAllocator.OpenDebt debt : group.debts) {
            MoneyTransaction source = debt.source;
            LinearLayout bill = new LinearLayout(this);
            bill.setOrientation(LinearLayout.VERTICAL);
            bill.setLayoutParams(verticalParams(16));
            container.addView(bill);

            addDetailText(bill, getString(R.string.debt_bill_summary,
                formatDate(source.occurredAt), displayNote(source.note)),
                R.style.TextAppearance_FinMana_Title, 0);
            addDetailText(bill, getString(R.string.debt_owed_amount,
                MoneyFormat.format(source.debtPrincipalAmount())),
                R.style.TextAppearance_FinMana_Body, 4);
            addDetailText(bill, getString(R.string.debt_repayment_summary,
                MoneyFormat.format(FinanceCalculator.repaidAmount(source, allTransactions)),
                MoneyFormat.format(debt.remainingAmount)),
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
            addRepaymentRows(bill, source);
        }
    }

    private boolean canResplit(MoneyTransaction source) {
        return !payableTab && source.type == TransactionType.EXPENSE && source.isAdvance()
            && !source.isSplitParent() && !source.isSplitPart();
    }

    private void addRepaymentRows(LinearLayout bill, MoneyTransaction source) {
        TransactionType expectedType = source.isPayable() ? TransactionType.EXPENSE : TransactionType.INCOME;
        List<MoneyTransaction> repayments = new ArrayList<>();
        for (MoneyTransaction transaction : allTransactions) {
            if (transaction.type == expectedType
                    && source.syncId.equals(transaction.reimbursementForSyncId)) {
                repayments.add(transaction);
            }
        }
        repayments.sort(Comparator.comparingLong((MoneyTransaction tx) -> tx.occurredAt).reversed());
        if (repayments.isEmpty()) {
            addDetailText(bill, getString(R.string.debt_no_details),
                R.style.TextAppearance_FinMana_BodySmall, 8);
            return;
        }
        addDetailText(bill, getString(R.string.debt_repayments),
            R.style.TextAppearance_FinMana_Label, 12);
        for (MoneyTransaction repayment : repayments) {
            String summary = getString(R.string.debt_bill_summary,
                formatDate(repayment.occurredAt), displayNote(repayment.note));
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
            && !transaction.internalTransfer && !transaction.isPayable()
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

    private List<RepaymentAllocator.OpenDebt> freshPersonDebts(TransactionType type, String personKey) {
        List<MoneyTransaction> fresh = app.getDatabase().transactionDao().getActiveList();
        List<RepaymentAllocator.OpenDebt> result = new ArrayList<>();
        for (RepaymentAllocator.OpenDebt debt : RepaymentAllocator.openDebts(type, fresh)) {
            if (personKey.equals(DebtNames.normalize(debt.counterparty))) result.add(debt);
        }
        return result;
    }

    private void finishSettlement(int messageResource) {
        runOnUiThread(() -> {
            settlementInProgress = false;
            if (!isFinishing() && !isDestroyed()) Toast.makeText(this, messageResource, Toast.LENGTH_SHORT).show();
        });
    }

    private void sendReminder(PersonGroup group) {
        StringBuilder bills = new StringBuilder();
        for (RepaymentAllocator.OpenDebt debt : group.debts) {
            if (debt.source == null) continue;
            if (bills.length() > 0) bills.append('\n');
            bills.append(getString(R.string.debt_bill_summary, formatDate(debt.occurredAt),
                displayNote(debt.source.note)));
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

    private static final class PersonGroup {
        final String key;
        final List<RepaymentAllocator.OpenDebt> debts = new ArrayList<>();
        String displayName = "";
        long totalRemaining;
        long latestOccurredAt = Long.MIN_VALUE;
        long oldestOccurredAt = Long.MAX_VALUE;

        PersonGroup(String key) {
            this.key = key;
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
        executor.shutdownNow();
        super.onDestroy();
    }
}
