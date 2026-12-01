package com.finmana.app;

import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

import com.finmana.app.data.TransactionType;
import com.finmana.app.data.importer.AiStatementMapper;
import com.finmana.app.data.importer.StatementBanks;
import com.finmana.app.data.importer.StatementEntry;
import com.finmana.app.data.importer.StatementImportService;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import java.text.SimpleDateFormat;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ImportStatementActivity extends BaseSettingsActivity {
    private static final int MAX_PREVIEW_ROWS = 150;
    private static final List<String> BANK_KEYS = Arrays.asList(
        "mb", "bidv", "vcb", "tcb", "vietinbank", "tpbank", "acb", "other");

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private StatementImportService service;
    private StatementImportService.Preview preview;
    private Uri lastUri;
    private boolean busy;

    private MaterialButton chooseButton, aiButton, commitButton;
    private MaterialAutoCompleteTextView bankDropdown;
    private View progress, failureGroup, previewGroup, commitBar;
    private TextView aiHint, period, matchedCount, newCount, importedCount, internalSummary;
    private TableLayout monthTable;
    private LinearLayout transactionList;

    private final ActivityResultLauncher<String[]> filePicker = registerForActivityResult(
        new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri != null) load(uri, false);
        });

    @Override
    protected int getContentLayoutId() { return R.layout.activity_import_statement; }

    @Override
    protected String getToolbarTitle() { return getString(R.string.import_statement_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        service = new StatementImportService((FinManaApplication) getApplication());
        chooseButton = findViewById(R.id.btnChooseStatement);
        aiButton = findViewById(R.id.btnTryStatementAi);
        commitButton = findViewById(R.id.btnCommitStatement);
        bankDropdown = findViewById(R.id.dropdownStatementBank);
        progress = findViewById(R.id.importProgress);
        failureGroup = findViewById(R.id.importFailureGroup);
        previewGroup = findViewById(R.id.importPreviewGroup);
        commitBar = findViewById(R.id.importCommitBar);
        aiHint = findViewById(R.id.textStatementAiHint);
        period = findViewById(R.id.textStatementPeriod);
        matchedCount = findViewById(R.id.textStatementMatchedCount);
        newCount = findViewById(R.id.textStatementNewCount);
        importedCount = findViewById(R.id.textStatementImportedCount);
        internalSummary = findViewById(R.id.textStatementInternalSummary);
        monthTable = findViewById(R.id.tableStatementMonths);
        transactionList = findViewById(R.id.listStatementTransactions);

        chooseButton.setOnClickListener(v -> filePicker.launch(new String[]{
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "text/csv", "application/csv", "text/*", "application/octet-stream"
        }));
        aiButton.setOnClickListener(v -> {
            if (lastUri != null) load(lastUri, true);
        });
        commitButton.setOnClickListener(v -> confirmCommit());
        configureBankDropdown();
    }

    private void configureBankDropdown() {
        List<String> labels = new ArrayList<>();
        for (String key : BANK_KEYS) labels.add(StatementBanks.label(key));
        bankDropdown.setAdapter(new ArrayAdapter<>(
            this, android.R.layout.simple_list_item_1, labels));
        bankDropdown.setOnItemClickListener((parent, view, position, id) -> {
            if (preview == null || busy || position < 0 || position >= BANK_KEYS.size()) return;
            String bankKey = BANK_KEYS.get(position);
            if (bankKey.equals(preview.bankKey)) return;
            setBusy(true);
            executor.execute(() -> {
                StatementImportService.Preview changed = service.rematch(preview, bankKey);
                runOnUiThread(() -> {
                    if (!isActive()) return;
                    preview = changed;
                    bindPreview();
                    setBusy(false);
                });
            });
        });
    }

    private void load(Uri uri, boolean allowAi) {
        if (busy) return;
        lastUri = uri;
        preview = null;
        setBusy(true);
        previewGroup.setVisibility(View.GONE);
        commitBar.setVisibility(View.GONE);
        failureGroup.setVisibility(View.GONE);
        executor.execute(() -> {
            StatementImportService.Preview loaded = null;
            try {
                loaded = service.load(uri, allowAi);
                if (loaded != null && loaded.entries.isEmpty()) loaded = null;
            } catch (Exception ignored) {
                // The UI deliberately shows one format-error message without exposing file contents.
            }
            final StatementImportService.Preview result = loaded;
            runOnUiThread(() -> {
                if (!isActive()) return;
                if (result == null) {
                    showFailure();
                } else {
                    preview = result;
                    bindPreview();
                    previewGroup.setVisibility(View.VISIBLE);
                    failureGroup.setVisibility(View.GONE);
                }
                setBusy(false);
            });
        });
    }

    private void showFailure() {
        previewGroup.setVisibility(View.GONE);
        failureGroup.setVisibility(View.VISIBLE);
        boolean configured = new AiStatementMapper(
            ((FinManaApplication) getApplication()).getSettingsStore()).isConfigured();
        aiButton.setEnabled(configured);
        aiHint.setVisibility(configured ? View.GONE : View.VISIBLE);
    }

    private void setBusy(boolean value) {
        busy = value;
        progress.setVisibility(value ? View.VISIBLE : View.GONE);
        chooseButton.setEnabled(!value);
        bankDropdown.setEnabled(!value);
        if (value) {
            aiButton.setEnabled(false);
            commitButton.setEnabled(false);
        } else {
            commitButton.setEnabled(hasWork());
        }
    }

    private void bindPreview() {
        int bankPosition = Math.max(0, BANK_KEYS.indexOf(preview.bankKey));
        bankDropdown.setText(StatementBanks.label(BANK_KEYS.get(bankPosition)), false);
        period.setText(getString(R.string.import_period_format,
            formatDate(preview.fromMillis), formatDate(preview.toMillis)));
        matchedCount.setText(String.valueOf(preview.result.matched.size()));
        newCount.setText(String.valueOf(preview.result.toInsert.size()));
        importedCount.setText(String.valueOf(preview.result.alreadyImported.size()));
        boolean hasInternal = preview.internalNew > 0 || preview.internalMarks > 0;
        internalSummary.setVisibility(hasInternal ? View.VISIBLE : View.GONE);
        if (hasInternal) {
            internalSummary.setText(getString(R.string.import_internal_summary,
                preview.internalNew, preview.internalMarks));
        }
        bindMonths();
        bindTransactions();
        int count = preview.result.toInsert.size();
        commitButton.setText(quantityText(count > 0
            ? R.plurals.import_add_count : R.plurals.import_mark_count,
            count > 0 ? count : preview.internalMarks));
        commitButton.setEnabled(hasWork());
        commitBar.setVisibility(hasWork() ? View.VISIBLE : View.GONE);
    }

    private boolean hasWork() {
        return preview != null && (!preview.result.toInsert.isEmpty()
            || preview.internalMarks > 0);
    }

    private String quantityText(int resourceId, int count) {
        return getResources().getQuantityString(resourceId, count, count);
    }

    private void bindMonths() {
        monthTable.removeAllViews();
        addMonthRow(getString(R.string.import_month), getString(R.string.import_total),
            getString(R.string.import_already_in_app), getString(R.string.import_to_add),
            getString(R.string.import_previously_imported), true);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("MM/yy", Locale.getDefault());
        for (StatementImportService.MonthStat stat : preview.months) {
            addMonthRow(formatter.format(stat.month), String.valueOf(stat.total),
                String.valueOf(stat.matched), String.valueOf(stat.toInsert),
                String.valueOf(stat.alreadyImported), false);
        }
    }

    private void addMonthRow(String month, String total, String matched,
                             String toInsert, String imported, boolean header) {
        TableRow row = new TableRow(this);
        int padding = dp(4);
        row.setPadding(0, padding, 0, padding);
        String[] values = {month, total, matched, toInsert, imported};
        for (int i = 0; i < values.length; i++) {
            TextView cell = new TextView(this);
            cell.setText(values[i]);
            cell.setTextAppearance(header
                ? R.style.TextAppearance_FinMana_Caption : R.style.TextAppearance_FinMana_BodySmall);
            cell.setGravity(i == 0 ? Gravity.START : Gravity.END);
            TableRow.LayoutParams params = i == 0
                ? new TableRow.LayoutParams(0, TableRow.LayoutParams.WRAP_CONTENT, 1f)
                : new TableRow.LayoutParams(TableRow.LayoutParams.WRAP_CONTENT,
                    TableRow.LayoutParams.WRAP_CONTENT);
            if (i > 0) params.setMarginStart(dp(6));
            cell.setLayoutParams(params);
            row.addView(cell);
        }
        monthTable.addView(row);
    }

    private void bindTransactions() {
        transactionList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        if (preview.result.toInsert.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.import_no_new_transactions);
            empty.setTextAppearance(R.style.TextAppearance_FinMana_BodySmall);
            transactionList.addView(empty);
            return;
        }
        int shown = Math.min(MAX_PREVIEW_ROWS, preview.result.toInsert.size());
        for (int i = 0; i < shown; i++) {
            StatementEntry entry = preview.result.toInsert.get(i);
            View row = inflater.inflate(R.layout.item_import_statement_transaction,
                transactionList, false);
            ((TextView) row.findViewById(R.id.textImportEntryDate))
                .setText(formatDateTime(entry.occurredAt));
            row.findViewById(R.id.textImportEntryInternal).setVisibility(
                preview.isInternal(entry) ? View.VISIBLE : View.GONE);
            TextView description = row.findViewById(R.id.textImportEntryDescription);
            description.setText(entry.description);
            description.setVisibility(isEmpty(entry.description) ? View.GONE : View.VISIBLE);
            TextView counterparty = row.findViewById(R.id.textImportEntryCounterparty);
            counterparty.setText(entry.counterparty);
            counterparty.setVisibility(isEmpty(entry.counterparty) ? View.GONE : View.VISIBLE);
            boolean income = entry.type == TransactionType.INCOME;
            TextView amount = row.findViewById(R.id.textImportEntryAmount);
            amount.setText(MoneyFormat.signed(entry.amount, income));
            amount.setTextColor(ContextCompat.getColor(this,
                income ? R.color.income : R.color.expense));
            transactionList.addView(row);
        }
        int remaining = preview.result.toInsert.size() - shown;
        if (remaining > 0) {
            TextView more = new TextView(this);
            more.setText(getString(R.string.import_more_transactions, remaining));
            more.setTextAppearance(R.style.TextAppearance_FinMana_BodySmall);
            more.setPadding(0, dp(8), 0, 0);
            transactionList.addView(more);
        }
    }

    private void confirmCommit() {
        if (preview == null || busy || !hasWork()) return;
        int count = preview.result.toInsert.size();
        boolean importing = count > 0;
        int actionCount = importing ? count : preview.internalMarks;
        String action = quantityText(importing
            ? R.plurals.import_add_count : R.plurals.import_mark_count, actionCount);
        String message = getString(importing
            ? R.string.import_confirm_message : R.string.import_confirm_marks_message, actionCount);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.import_confirm_title)
            .setMessage(message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(action, (d, which) -> commit())
            .create();
        dialog.show();
    }

    private void commit() {
        if (preview == null || busy) return;
        setBusy(true);
        executor.execute(() -> {
            int inserted = 0;
            boolean committed = false;
            try {
                inserted = service.commit(preview);
                committed = true;
            } catch (Exception ignored) {
                // Keep the preview available so the user can retry.
            }
            final int count = inserted;
            final boolean succeeded = committed;
            runOnUiThread(() -> {
                if (!isActive()) return;
                if (!succeeded) {
                    setBusy(false);
                    Toast.makeText(this, R.string.import_commit_failed, Toast.LENGTH_SHORT).show();
                } else {
                    String message = quantityText(count > 0
                        ? R.plurals.import_added_count : R.plurals.import_marked_count,
                        count > 0 ? count : preview.internalMarks);
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                    finish();
                }
            });
        });
    }

    private String formatDate(long millis) {
        return new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date(millis));
    }

    private String formatDateTime(long millis) {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
            .format(new Date(millis));
    }

    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private boolean isActive() {
        return !isFinishing() && !isDestroyed();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}
