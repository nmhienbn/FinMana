package com.finmana.app;

import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.finmana.app.data.TransactionRepository;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

public class SettingsDataActivity extends BaseSettingsActivity {
    private MaterialButton btnCheckSync;
    private boolean syncCheckRunning;

    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_data; }
    @Override
    protected String getToolbarTitle() { return "Dữ liệu & sao lưu"; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        findViewById(R.id.btnExportCsv).setOnClickListener(v ->
            Toast.makeText(this, "Xuất CSV...", Toast.LENGTH_SHORT).show());

        findViewById(R.id.btnExportExcel).setOnClickListener(v ->
            Toast.makeText(this, "Xuất Excel...", Toast.LENGTH_SHORT).show());

        findViewById(R.id.btnExportSheets).setOnClickListener(v ->
            Toast.makeText(this, "Xuất Google Sheet...", Toast.LENGTH_SHORT).show());

        findViewById(R.id.btnBackup).setOnClickListener(v ->
            Toast.makeText(this, "Tạo bản sao lưu...", Toast.LENGTH_SHORT).show());

        findViewById(R.id.btnRestore).setOnClickListener(v ->
            Toast.makeText(this, "Khôi phục từ file...", Toast.LENGTH_SHORT).show());

        findViewById(R.id.btnRestoreAll).setOnClickListener(v ->
            Toast.makeText(this, "Khôi phục giao dịch...", Toast.LENGTH_SHORT).show());

        findViewById(R.id.cardRecycleBin).setOnClickListener(v ->
            startActivity(new android.content.Intent(this, RecycleBinActivity.class)));

        btnCheckSync = findViewById(R.id.btnCheckSync);
        btnCheckSync.setOnClickListener(v -> runSyncDiagnostic());
    }

    private void runSyncDiagnostic() {
        if (syncCheckRunning) return;
        syncCheckRunning = true;
        btnCheckSync.setEnabled(false);
        btnCheckSync.setText("Đang kiểm tra...");
        List<String> lines = new ArrayList<>();
        lines.add("Bắt đầu kiểm tra đồng bộ…");

        new Thread(() -> {
            try {
                FinManaApplication app = (FinManaApplication) getApplication();
                TransactionRepository.SyncResult result = app.getRepository().syncAll(
                    (step, total, message) -> {
                        synchronized (lines) {
                            lines.add(step > 0 ? "[" + step + "/" + total + "] " + message : message);
                        }
                    });
                synchronized (lines) {
                    lines.add("HOÀN TẤT: " + result.summary());
                }
            } catch (Exception e) {
                android.util.Log.e("FinMana-Sync", "Sync diagnostic failed", e);
                synchronized (lines) {
                    lines.add("THẤT BẠI: " + diagnosticMessage(e));
                }
            }
            runOnUiThread(() -> {
                syncCheckRunning = false;
                btnCheckSync.setEnabled(true);
                btnCheckSync.setText("Kiểm tra đồng bộ");
                if (!isFinishing() && !isDestroyed()) showDiagnosticDialog(lines);
            });
        }, "FinMana-Sync-Diagnostic").start();
    }

    private static String diagnosticMessage(Exception error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) message = error.getClass().getSimpleName();
        return message;
    }

    private void showDiagnosticDialog(List<String> lines) {
        StringBuilder text = new StringBuilder();
        synchronized (lines) {
            for (String line : lines) {
                if (text.length() > 0) text.append('\n');
                text.append(line);
            }
        }
        TextView logView = new TextView(this);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        logView.setPadding(padding, padding / 2, padding, padding);
        logView.setTextIsSelectable(true);
        logView.setText(text.toString());
        ScrollView scrollView = new ScrollView(this);
        scrollView.addView(logView);
        new AlertDialog.Builder(this)
            .setTitle("Kiểm tra đồng bộ")
            .setView(scrollView)
            .setPositiveButton("Đóng", null)
            .show();
    }
}
