package com.finmana.app.notification;

import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.finmana.app.DisplayLabels;
import com.finmana.app.EditTransactionBottomSheet;
import com.finmana.app.CounterpartyExtractor;
import com.finmana.app.FinManaApplication;
import com.finmana.app.MoneyFormat;
import com.finmana.app.R;
import com.finmana.app.SplitTransactionActivity;
import com.finmana.app.ShareBillActivity;
import com.finmana.app.ThemeHelper;
import com.finmana.app.data.Category;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.RepaymentAllocator;
import com.finmana.app.data.TransactionType;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class QuickNoteActivity extends AppCompatActivity {
    public static final String EXTRA_TRANSACTION_ID = "transaction_id";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private long transactionId;
    private MoneyTransaction transaction;
    private RepaymentAllocator.MatchSuggestion repaymentSuggestion;
    private List<String> categoryNames = new ArrayList<>();

    private TextView textAmount;
    private TextView textDetails;
    private TextView textRawNotification;
    private MaterialButton buttonRawNotification;
    private TextInputEditText editNote;
    private ChipGroup chipGroupCategories;
    private Button buttonSave;
    private Button buttonSkip;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        setTheme(ThemeHelper.getQuickNoteThemeResId(this));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_quick_note);
        setTitle(R.string.quick_note_activity_title);

        transactionId = getIntent().getLongExtra(EXTRA_TRANSACTION_ID, -1);
        if (transactionId < 0) {
            finish();
            return;
        }
        QuickNoteNotifier.cancel(this, transactionId);

        textAmount = findViewById(R.id.textQuickNoteAmount);
        textDetails = findViewById(R.id.textQuickNoteDetails);
        textRawNotification = findViewById(R.id.textQuickNoteRaw);
        buttonRawNotification = findViewById(R.id.buttonQuickNoteRaw);
        editNote = findViewById(R.id.editQuickNote);
        chipGroupCategories = findViewById(R.id.chipGroupQuickNoteCategories);
        buttonSave = findViewById(R.id.buttonQuickNoteSave);
        buttonSkip = findViewById(R.id.buttonQuickNoteSkip);
        android.widget.Button buttonSplit = findViewById(R.id.buttonQuickNoteSplit);

        buttonSave.setEnabled(false);
        buttonSave.setOnClickListener(v -> save());
        buttonSkip.setOnClickListener(v -> {
            QuickNoteNotifier.cancel(this, transactionId);
            finish();
        });
        buttonRawNotification.setOnClickListener(v -> toggleRawNotification());
        buttonSplit.setOnClickListener(v -> {
            startActivity(new android.content.Intent(this, SplitTransactionActivity.class)
                .putExtra(SplitTransactionActivity.EXTRA_TRANSACTION_ID, transactionId));
            finish();
        });
        findViewById(R.id.buttonQuickNoteShareBill).setOnClickListener(v -> {
            startActivity(new android.content.Intent(this, ShareBillActivity.class)
                .putExtra(ShareBillActivity.EXTRA_TRANSACTION_ID, transactionId));
            finish();
        });
        findViewById(R.id.buttonQuickNoteRepaymentConfirm).setOnClickListener(v -> confirmRepayment());
        findViewById(R.id.buttonQuickNoteRepaymentEdit).setOnClickListener(v -> {
            if (transaction == null) return;
            EditTransactionBottomSheet.newInstance(transaction)
                .show(getSupportFragmentManager(), "quick_note_repayment");
        });

        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        loadTransaction();
    }

    private void loadTransaction() {
        executor.execute(() -> {
            FinManaApplication app = (FinManaApplication) getApplication();
            MoneyTransaction loaded = app.getRepository().getById(transactionId);
            Set<String> orderedNames = new LinkedHashSet<>();
            if (loaded != null) {
                // Ingest has already stored CategorySuggester's result; keep it first.
                if (!loaded.category.trim().isEmpty()
                        && !MoneyTransaction.SPLIT_CATEGORY.equals(loaded.category)) {
                    orderedNames.add(loaded.category);
                }
                orderedNames.addAll(app.getDatabase().transactionDao()
                    .getMostUsedCategories(loaded.type.name(), 100));
                for (Category category : app.getRepository().getCategoriesByType(loaded.type)) {
                    orderedNames.add(category.name);
                }
            }
            RepaymentAllocator.MatchSuggestion suggestion = loaded == null ? null
                : RepaymentAllocator.suggestMatch(
                    CounterpartyExtractor.extract(loaded.rawNotification), loaded.type,
                    app.getDatabase().transactionDao().getActiveList());
            List<String> names = new ArrayList<>(orderedNames);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (loaded == null) {
                    QuickNoteNotifier.cancel(this, transactionId);
                    finish();
                    return;
                }
                transaction = loaded;
                repaymentSuggestion = loaded.isRepayment() ? null : suggestion;
                categoryNames = names;
                bindTransaction();
            });
        });
    }

    private void bindTransaction() {
        findViewById(R.id.buttonQuickNoteSplit).setVisibility(
            transaction.internalTransfer || transaction.isPayable() ? View.GONE : View.VISIBLE);
        findViewById(R.id.buttonQuickNoteShareBill).setVisibility(
            transaction.type == TransactionType.EXPENSE && !transaction.internalTransfer
                && !transaction.isPayable() ? View.VISIBLE : View.GONE);
        boolean income = transaction.type == TransactionType.INCOME;
        textAmount.setText(MoneyFormat.signed(transaction.amount, income));
        textAmount.setTextColor(ContextCompat.getColor(this,
            income ? R.color.color_income : R.color.color_expense));

        String type = getString(income ? R.string.transaction_income : R.string.transaction_expense);
        String time = new SimpleDateFormat("HH:mm · dd/MM/yyyy", Locale.getDefault())
            .format(new Date(transaction.occurredAt));
        textDetails.setText(getString(R.string.transaction_details_multiline, type,
            DisplayLabels.sourceName(this, transaction.sourceName), time));
        editNote.setText(transaction.note);
        editNote.setSelection(editNote.length());
        View suggestionCard = findViewById(R.id.cardQuickNoteRepayment);
        suggestionCard.setVisibility(repaymentSuggestion == null ? View.GONE : View.VISIBLE);
        if (repaymentSuggestion != null) {
            String bill = getString(R.string.debt_list_title);
            if (!repaymentSuggestion.openDebts.isEmpty()
                    && repaymentSuggestion.openDebts.get(0).source != null) {
                MoneyTransaction source = repaymentSuggestion.openDebts.get(0).source;
                bill = source.note.isEmpty() ? DisplayLabels.category(this, source.category) : source.note;
            }
            ((TextView) findViewById(R.id.textQuickNoteRepayment)).setText(getString(
                transaction.type == TransactionType.INCOME ? R.string.repayment_suggestion_receivable
                    : R.string.repayment_suggestion_payable,
                repaymentSuggestion.counterparty, bill));
        }
        textRawNotification.setText(transaction.rawNotification);
        buttonRawNotification.setVisibility(transaction.rawNotification.isEmpty() ? View.GONE : View.VISIBLE);

        chipGroupCategories.removeAllViews();
        int selectedChipId = View.NO_ID;
        for (String name : categoryNames) {
            Chip chip = new Chip(this);
            chip.setId(View.generateViewId());
            chip.setTag(name);
            chip.setText(DisplayLabels.category(this, name));
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            chipGroupCategories.addView(chip);
            if (name.equals(transaction.category)) selectedChipId = chip.getId();
        }
        if (selectedChipId != View.NO_ID) {
            chipGroupCategories.check(selectedChipId);
        } else if (chipGroupCategories.getChildCount() > 0) {
            chipGroupCategories.check(chipGroupCategories.getChildAt(0).getId());
        }

        buttonSave.setEnabled(true);
        editNote.requestFocus();
        editNote.postDelayed(() -> {
            InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.showSoftInput(editNote, InputMethodManager.SHOW_IMPLICIT);
        }, 150);
    }

    private void toggleRawNotification() {
        boolean showing = textRawNotification.getVisibility() == View.VISIBLE;
        textRawNotification.setVisibility(showing ? View.GONE : View.VISIBLE);
        buttonRawNotification.setText(showing ? R.string.show_raw_notification
            : R.string.hide_raw_notification);
    }

    private void confirmRepayment() {
        if (transaction == null || repaymentSuggestion == null) return;
        findViewById(R.id.buttonQuickNoteRepaymentConfirm).setEnabled(false);
        RepaymentAllocator.Result result = RepaymentAllocator.allocate(transaction.type,
            transaction.amount, repaymentSuggestion.openDebts);
        executor.execute(() -> {
            try {
                ((FinManaApplication) getApplication()).getRepository()
                    .applyRepayment(transactionId, result);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, R.string.repayment_applied, Toast.LENGTH_SHORT).show();
                    QuickNoteNotifier.cancel(this, transactionId);
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    findViewById(R.id.buttonQuickNoteRepaymentConfirm).setEnabled(true);
                    Toast.makeText(this, R.string.repayment_apply_error, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void save() {
        if (transaction == null) return;
        String note = editNote.getText() == null ? "" : editNote.getText().toString().trim();
        String category = transaction.category;
        int checkedId = chipGroupCategories.getCheckedChipId();
        Chip checkedChip = checkedId == View.NO_ID ? null : chipGroupCategories.findViewById(checkedId);
        if (checkedChip != null && checkedChip.getTag() instanceof String) {
            category = (String) checkedChip.getTag();
        }

        buttonSave.setEnabled(false);
        buttonSkip.setEnabled(false);
        String finalCategory = category;
        executor.execute(() -> {
            try {
                FinManaApplication app = (FinManaApplication) getApplication();
                app.getRepository().updateQuickNote(transactionId, note, finalCategory);
                runOnUiThread(() -> {
                    QuickNoteNotifier.cancel(this, transactionId);
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    buttonSave.setEnabled(true);
                    buttonSkip.setEnabled(true);
                    Toast.makeText(this, R.string.quick_note_save_error, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}
