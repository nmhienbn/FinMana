package com.finmana.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModelProvider;

import com.finmana.app.data.AppSettings;
import com.finmana.app.data.SettingsStore;
import com.finmana.app.data.TransactionRepository;
import com.finmana.app.sync.SyncScheduler;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.Scope;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;

public class SettingsAccountActivity extends BaseSettingsActivity {
    private MainViewModel viewModel;
    private SettingsStore settingsStore;
    private TextView textGoogleEmail, textConnectionStatus, textSheetId, textSyncStep;
    private MaterialButton btnSync, btnCheckSync;
    private Button btnSignIn;
    private LinearLayout layoutSyncProgress;
    private ProgressBar progressSync;
    private ActivityResultLauncher<Intent> signInLauncher;
    private boolean syncCheckRunning;

    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_account; }
    @Override
    protected String getToolbarTitle() { return getString(R.string.settings_backup_sync_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);
        settingsStore = ((FinManaApplication) getApplication()).getSettingsStore();

        textGoogleEmail = findViewById(R.id.textGoogleEmail);
        textConnectionStatus = findViewById(R.id.textConnectionStatus);
        textSheetId = findViewById(R.id.textSheetId);
        btnSync = findViewById(R.id.btnSync);
        btnSignIn = findViewById(R.id.btnSignIn);
        textSyncStep = findViewById(R.id.textSyncStep);
        layoutSyncProgress = findViewById(R.id.layoutSyncProgress);
        progressSync = findViewById(R.id.progressSync);
        btnCheckSync = findViewById(R.id.btnCheckSync);

        signInLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> updateGoogleUI());

        btnSignIn.setOnClickListener(v -> {
            GoogleSignInOptions options = new GoogleSignInOptions.Builder(
                GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail()
                .requestScopes(
                    new Scope("https://www.googleapis.com/auth/drive.file"),
                    new Scope("https://www.googleapis.com/auth/spreadsheets"))
                .build();
            var client = GoogleSignIn.getClient(this, options);
            client.signOut().addOnCompleteListener(t ->
                signInLauncher.launch(client.getSignInIntent()));
        });

        btnSync.setOnClickListener(v -> viewModel.sync());
        bindAutoSyncSwitches();

        SettingsControls.disableComingSoon(findViewById(R.id.btnBackup));
        SettingsControls.disableComingSoon(findViewById(R.id.btnRestore));
        btnCheckSync.setEnabled(!BuildConfig.DEMO_MODE);
        btnCheckSync.setOnClickListener(v -> runSyncDiagnostic());

        viewModel.settings.observe(this, settings -> {
            if (settings.driveFolderId != null && !settings.driveFolderId.isEmpty()) {
                textSheetId.setText(R.string.settings_account_folder_connected);
                textSheetId.setVisibility(View.VISIBLE);
            } else {
                textSheetId.setVisibility(View.GONE);
            }
        });

        viewModel.syncState.observe(this, state -> {
            if (state == null) return;
            if (state.syncing) {
                btnSync.setEnabled(false);
                btnSync.setText(R.string.settings_account_syncing);
                btnSync.setIcon(null);
                layoutSyncProgress.setVisibility(View.VISIBLE);
                textSyncStep.setText(state.message);
                int pct = state.totalSteps > 0 ? (state.step * 100 / state.totalSteps) : 0;
                progressSync.setProgress(pct);
            } else {
                btnSync.setEnabled(true);
                btnSync.setText(R.string.settings_account_sync_now);
                btnSync.setIconResource(R.drawable.ic_cloud_upload);
                if (state.message != null && !state.message.isEmpty()) {
                    layoutSyncProgress.setVisibility(View.VISIBLE);
                    textSyncStep.setText(state.message);
                    progressSync.setProgress(100);
                    btnSync.postDelayed(() -> layoutSyncProgress.setVisibility(View.GONE), 3000);
                } else {
                    layoutSyncProgress.setVisibility(View.GONE);
                }
            }
        });

        viewModel.status.observe(this, msg -> {
            if (msg != null) viewModel.clearStatus();
        });

        updateGoogleUI();
    }

    private void bindAutoSyncSwitches() {
        MaterialSwitch autoSync = findViewById(R.id.switchAutoSync);
        MaterialSwitch wifiOnly = findViewById(R.id.switchWifiOnly);
        MaterialSwitch lowBattery = findViewById(R.id.switchLowBattery);
        AppSettings settings = settingsStore.get();
        autoSync.setChecked(settings.autoSyncOnChange);
        wifiOnly.setChecked(settings.syncWifiOnly);
        lowBattery.setChecked(settings.syncOnLowBattery);

        bindSwitchRow(R.id.rowAutoSync, autoSync);
        bindSwitchRow(R.id.rowWifiOnly, wifiOnly);
        bindSwitchRow(R.id.rowLowBattery, lowBattery);

        autoSync.setOnCheckedChangeListener((button, checked) -> {
            settingsStore.saveAutoSyncOnChange(checked);
            if (checked) SyncScheduler.enqueueAuto(this);
            else SyncScheduler.cancelAuto(this);
        });
        wifiOnly.setOnCheckedChangeListener((button, checked) -> {
            settingsStore.saveSyncWifiOnly(checked);
            SyncScheduler.enqueueAuto(this);
        });
        lowBattery.setOnCheckedChangeListener((button, checked) -> {
            settingsStore.saveSyncOnLowBattery(checked);
            SyncScheduler.enqueueAuto(this);
        });
    }

    private void bindSwitchRow(int rowId, MaterialSwitch materialSwitch) {
        findViewById(rowId).setOnClickListener(v -> materialSwitch.toggle());
    }

    private void runSyncDiagnostic() {
        if (syncCheckRunning) return;
        syncCheckRunning = true;
        btnCheckSync.setEnabled(false);
        btnCheckSync.setText(R.string.settings_data_checking_sync);
        List<String> lines = new ArrayList<>();
        lines.add(getString(R.string.settings_data_sync_check_started));

        new Thread(() -> {
            try {
                FinManaApplication app = (FinManaApplication) getApplication();
                TransactionRepository.SyncResult result = app.getRepository().syncAll(
                    (step, total, message) -> {
                        synchronized (lines) {
                            lines.add(step > 0
                                ? getString(R.string.settings_data_sync_step, step, total, message)
                                : message);
                        }
                    });
                synchronized (lines) {
                    lines.add(getString(R.string.settings_data_sync_complete, result.summary()));
                }
            } catch (Exception e) {
                android.util.Log.e("FinMana-Sync", "Sync diagnostic failed", e);
                synchronized (lines) {
                    lines.add(getString(R.string.settings_data_sync_failed, diagnosticMessage(e)));
                }
            }
            runOnUiThread(() -> {
                syncCheckRunning = false;
                btnCheckSync.setEnabled(true);
                btnCheckSync.setText(R.string.settings_data_check_sync);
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
            .setTitle(R.string.settings_data_check_sync)
            .setView(scrollView)
            .setPositiveButton(R.string.action_close, null)
            .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateGoogleUI();
    }

    private void updateGoogleUI() {
        if (BuildConfig.DEMO_MODE) {
            textGoogleEmail.setText("");
            textConnectionStatus.setText(R.string.demo_local_only);
            textConnectionStatus.setTextColor(getColor(R.color.warning));
            btnSignIn.setEnabled(false);
            btnSync.setEnabled(false);
            layoutSyncProgress.setVisibility(View.GONE);
            return;
        }
        var account = GoogleSignIn.getLastSignedInAccount(this);
        if (account != null && account.getEmail() != null) {
            textGoogleEmail.setText(account.getEmail());
            textConnectionStatus.setText(R.string.settings_account_connected);
            textConnectionStatus.setTextColor(getColor(R.color.color_income));
            btnSignIn.setText(R.string.settings_account_change_account);
            MainViewModel.SyncState s = viewModel.syncState.getValue();
            btnSync.setEnabled(s == null || !s.syncing);
        } else {
            textGoogleEmail.setText("");
            textConnectionStatus.setText(R.string.settings_account_not_connected);
            textConnectionStatus.setTextColor(getColor(R.color.warning));
            btnSignIn.setText(R.string.settings_account_sign_in_google);
            btnSync.setEnabled(false);
        }
    }
}
