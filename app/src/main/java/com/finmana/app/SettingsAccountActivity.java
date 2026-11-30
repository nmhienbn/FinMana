package com.finmana.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.Scope;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;

public class SettingsAccountActivity extends BaseSettingsActivity {
    private MainViewModel viewModel;
    private TextView textGoogleEmail, textConnectionStatus, textSheetId, textSyncStep;
    private MaterialButton btnSync;
    private Button btnSignIn;
    private LinearLayout layoutSyncProgress;
    private ProgressBar progressSync;
    private ActivityResultLauncher<Intent> signInLauncher;

    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_account; }
    @Override
    protected String getToolbarTitle() { return getString(R.string.settings_account_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);

        textGoogleEmail = findViewById(R.id.textGoogleEmail);
        textConnectionStatus = findViewById(R.id.textConnectionStatus);
        textSheetId = findViewById(R.id.textSheetId);
        btnSync = findViewById(R.id.btnSync);
        btnSignIn = findViewById(R.id.btnSignIn);
        textSyncStep = findViewById(R.id.textSyncStep);
        layoutSyncProgress = findViewById(R.id.layoutSyncProgress);
        progressSync = findViewById(R.id.progressSync);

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

        bindSwitchRow(R.id.rowAutoSync, R.id.switchAutoSync);
        bindSwitchRow(R.id.rowWifiOnly, R.id.switchWifiOnly);
        bindSwitchRow(R.id.rowLowBattery, R.id.switchLowBattery);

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

    private void bindSwitchRow(int rowId, int switchId) {
        MaterialSwitch materialSwitch = findViewById(switchId);
        findViewById(rowId).setOnClickListener(v -> materialSwitch.toggle());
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
