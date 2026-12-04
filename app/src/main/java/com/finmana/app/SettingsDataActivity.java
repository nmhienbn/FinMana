package com.finmana.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.finmana.app.data.AppDatabase;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionKind;
import com.finmana.app.data.TransactionType;
import com.finmana.app.data.export.CsvExporter;
import com.finmana.app.data.export.TransactionExportRows;
import com.finmana.app.data.export.XlsxWriter;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SettingsDataActivity extends BaseSettingsActivity {
    private static final String PERIOD_REQUEST = "settings_data_export_period";
    private static final String PICKER_TAG = "settings_data_export_period_picker";
    private static final String FORMAT_CSV = "csv";
    private static final String FORMAT_XLSX = "xlsx";
    private static final String CSV_MIME = "text/csv";
    private static final String XLSX_MIME =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String STATE_FORMAT = "export_format";
    private static final String STATE_PERIOD_MODE = "export_period_mode";
    private static final String STATE_PERIOD_START = "export_period_start";
    private static final String STATE_PERIOD_END = "export_period_end";
    private static final long NO_DATE = Long.MIN_VALUE;
    private static final DateTimeFormatter FILE_DATE =
        DateTimeFormatter.ofPattern("yyyyMMdd", Locale.ROOT);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private MaterialButton excelButton;
    private MaterialButton csvButton;
    private View progress;
    private boolean busy;

    @Nullable private String pendingFormat;
    @Nullable private String pendingPeriodMode;
    @Nullable private LocalDate pendingStart;
    @Nullable private LocalDate pendingEnd;

    private final ActivityResultLauncher<String> csvDocument = registerForActivityResult(
        new ActivityResultContracts.CreateDocument(CSV_MIME), this::onDocumentCreated);
    private final ActivityResultLauncher<String> xlsxDocument = registerForActivityResult(
        new ActivityResultContracts.CreateDocument(XLSX_MIME), this::onDocumentCreated);

    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_data; }

    @Override
    protected String getToolbarTitle() { return getString(R.string.settings_import_export_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        restorePendingExport(savedInstanceState);

        excelButton = findViewById(R.id.btnExportExcel);
        csvButton = findViewById(R.id.btnExportCsv);
        progress = findViewById(R.id.layoutExportProgress);

        findViewById(R.id.cardImportStatement).setOnClickListener(v ->
            startActivity(new Intent(this, ImportStatementActivity.class)));
        excelButton.setOnClickListener(v -> showPeriodPicker(FORMAT_XLSX));
        csvButton.setOnClickListener(v -> showPeriodPicker(FORMAT_CSV));
        SettingsControls.disableComingSoon(findViewById(R.id.btnExportSheets));

        getSupportFragmentManager().setFragmentResultListener(PERIOD_REQUEST, this,
            (key, result) -> {
                PeriodPickerResult picked = PeriodPickerResult.fromBundle(result);
                if (picked != null) onPeriodPicked(picked);
            });
    }

    private void showPeriodPicker(@NonNull String format) {
        if (busy || getSupportFragmentManager().findFragmentByTag(PICKER_TAG) != null) return;
        pendingFormat = format;
        PeriodPickerSheet.newInstance(PERIOD_REQUEST, PeriodPickerResult.ALL, LocalDate.now(),
            null, null, true, true).show(getSupportFragmentManager(), PICKER_TAG);
    }

    private void onPeriodPicked(@NonNull PeriodPickerResult picked) {
        if (busy || !isSupportedFormat(pendingFormat)) return;
        if (!PeriodPickerResult.ALL.equals(picked.mode)
                && (picked.start == null || picked.end == null)) return;
        pendingPeriodMode = picked.mode;
        pendingStart = picked.start;
        pendingEnd = picked.end;

        String name = exportFileName(pendingFormat);
        try {
            if (FORMAT_CSV.equals(pendingFormat)) csvDocument.launch(name);
            else xlsxDocument.launch(name);
        } catch (Exception error) {
            showError(R.string.settings_data_export_failed, error);
        }
    }

    private void onDocumentCreated(@Nullable Uri uri) {
        if (uri == null || busy || !isSupportedFormat(pendingFormat)) return;
        String format = pendingFormat;
        String mode = pendingPeriodMode;
        LocalDate start = pendingStart;
        LocalDate end = pendingEnd;
        pendingFormat = null;
        writeExport(uri, format, mode, start, end);
    }

    private void writeExport(@NonNull Uri uri, @NonNull String format, @Nullable String mode,
                             @Nullable LocalDate start, @Nullable LocalDate end) {
        setBusy(true);
        List<String> headers = exportHeaders();
        TransactionExportRows.Labels labels = exportLabels();
        ZoneId zone = ZoneId.systemDefault();
        long from = PeriodPickerResult.ALL.equals(mode) || start == null ? Long.MIN_VALUE
            : start.atStartOfDay(zone).toInstant().toEpochMilli();
        long to = PeriodPickerResult.ALL.equals(mode) || end == null ? Long.MAX_VALUE
            : end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        String sheetName = getString(R.string.settings_data_export_sheet_name);

        executor.execute(() -> {
            try {
                List<MoneyTransaction> transactions = AppDatabase.create(getApplicationContext())
                    .transactionDao().getActiveList();
                List<List<Object>> rows = TransactionExportRows.build(
                    transactions, headers, from, to, zone, labels);
                OutputStream stream = getContentResolver().openOutputStream(uri, "w");
                if (stream == null) throw new IOException();
                try (OutputStream buffered = new BufferedOutputStream(stream)) {
                    if (FORMAT_CSV.equals(format)) CsvExporter.write(buffered, rows);
                    else XlsxWriter.write(buffered, rows, sheetName);
                }
                int count = Math.max(0, rows.size() - 1);
                runOnUiThread(() -> {
                    if (!isActive()) return;
                    setBusy(false);
                    showExportComplete(uri, FORMAT_CSV.equals(format) ? CSV_MIME : XLSX_MIME, count);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!isActive()) return;
                    setBusy(false);
                    showError(R.string.settings_data_export_failed, error);
                });
            }
        });
    }

    private List<String> exportHeaders() {
        return Arrays.asList(
            getString(R.string.settings_data_export_header_date),
            getString(R.string.settings_data_export_header_time),
            getString(R.string.settings_data_export_header_type),
            getString(R.string.settings_data_export_header_amount),
            getString(R.string.settings_data_export_header_category),
            getString(R.string.settings_data_export_header_note),
            getString(R.string.settings_data_export_header_source),
            getString(R.string.settings_data_export_header_kind),
            getString(R.string.settings_data_export_header_party),
            getString(R.string.settings_data_export_header_advanced),
            getString(R.string.settings_data_export_header_from_account),
            getString(R.string.settings_data_export_header_to_account),
            getString(R.string.settings_data_export_header_parent),
            getString(R.string.settings_data_export_header_id));
    }

    private TransactionExportRows.Labels exportLabels() {
        return new TransactionExportRows.Labels() {
            @Override
            public String type(TransactionType type) {
                return getString(type == TransactionType.INCOME
                    ? R.string.settings_data_export_type_income
                    : R.string.settings_data_export_type_expense);
            }

            @Override
            public String category(String rawCategory) {
                return DisplayLabels.category(SettingsDataActivity.this, rawCategory);
            }

            @Override
            public String source(String rawSource) {
                return DisplayLabels.sourceName(SettingsDataActivity.this, rawSource);
            }

            @Override
            public String kind(TransactionKind kind, TransactionType type) {
                switch (kind) {
                    case BILL_OR_ADVANCE:
                        return getString(R.string.tx_kind_bill_title);
                    case RECEIVABLE_LOAN:
                        return getString(R.string.tx_kind_loan_title);
                    case REPAYMENT:
                        return getString(type == TransactionType.INCOME
                            ? R.string.tx_kind_receive_repayment_title : R.string.tx_kind_repayment_title);
                    case REFUND:
                        return getString(R.string.tx_kind_refund_title);
                    case INTERNAL_TRANSFER:
                        return getString(R.string.tx_kind_purpose_internal_transfer);
                    case ORDINARY:
                    default:
                        return getString(type == TransactionType.INCOME
                            ? R.string.tx_kind_income_title : R.string.tx_kind_personal_expense_title);
                }
            }
        };
    }

    private String exportFileName(@NonNull String format) {
        String label = PeriodPickerResult.ALL.equals(pendingPeriodMode) || pendingStart == null
            ? "tat-ca" : periodLabel(pendingPeriodMode, pendingStart, pendingEnd);
        String extension = FORMAT_CSV.equals(format) ? ".csv" : ".xlsx";
        return "FinMana_" + label + "_" + FILE_DATE.format(LocalDate.now()) + extension;
    }

    @NonNull
    private static String periodLabel(@NonNull String mode, @NonNull LocalDate start,
                                      @Nullable LocalDate end) {
        if (PeriodPickerResult.MONTH.equals(mode)) return YearMonth.from(start).toString();
        if (PeriodPickerResult.YEAR.equals(mode)) return String.valueOf(start.getYear());
        if (PeriodPickerResult.QUARTER.equals(mode)) {
            return start.getYear() + "-Q" + ((start.getMonthValue() - 1) / 3 + 1);
        }
        if (PeriodPickerResult.DAY.equals(mode) || end == null) return start.toString();
        return start + "_" + end;
    }

    private void showExportComplete(@NonNull Uri uri, @NonNull String mime, int count) {
        Snackbar.make(findViewById(android.R.id.content),
                getString(R.string.settings_data_export_complete, count), Snackbar.LENGTH_LONG)
            .setAction(R.string.settings_data_export_share_action,
                v -> shareExport(uri, mime))
            .show();
    }

    private void shareExport(@NonNull Uri uri, @NonNull String mime) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(mime);
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send,
                getString(R.string.settings_data_export_share_chooser)));
        } catch (Exception error) {
            showError(R.string.settings_data_export_share_failed, error);
        }
    }

    private void showError(int messageResource, @NonNull Exception error) {
        if (!isActive()) return;
        String detail = error.getMessage();
        if (detail == null || detail.trim().isEmpty()) {
            detail = getString(R.string.settings_data_export_error_unknown);
        }
        Snackbar.make(findViewById(android.R.id.content),
            getString(messageResource, detail), Snackbar.LENGTH_LONG).show();
    }

    private void setBusy(boolean value) {
        busy = value;
        progress.setVisibility(value ? View.VISIBLE : View.GONE);
        excelButton.setEnabled(!value);
        csvButton.setEnabled(!value);
    }

    private static boolean isSupportedFormat(@Nullable String format) {
        return FORMAT_CSV.equals(format) || FORMAT_XLSX.equals(format);
    }

    private void restorePendingExport(@Nullable Bundle state) {
        if (state == null) return;
        pendingFormat = state.getString(STATE_FORMAT);
        pendingPeriodMode = state.getString(STATE_PERIOD_MODE);
        long start = state.getLong(STATE_PERIOD_START, NO_DATE);
        long end = state.getLong(STATE_PERIOD_END, NO_DATE);
        pendingStart = start == NO_DATE ? null : LocalDate.ofEpochDay(start);
        pendingEnd = end == NO_DATE ? null : LocalDate.ofEpochDay(end);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putString(STATE_FORMAT, pendingFormat);
        outState.putString(STATE_PERIOD_MODE, pendingPeriodMode);
        outState.putLong(STATE_PERIOD_START,
            pendingStart == null ? NO_DATE : pendingStart.toEpochDay());
        outState.putLong(STATE_PERIOD_END,
            pendingEnd == null ? NO_DATE : pendingEnd.toEpochDay());
        super.onSaveInstanceState(outState);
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
