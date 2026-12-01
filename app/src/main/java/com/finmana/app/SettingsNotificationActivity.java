package com.finmana.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.materialswitch.MaterialSwitch;

public class SettingsNotificationActivity extends BaseSettingsActivity {
    private MainViewModel viewModel;
    private TextView textNotifStatus;
    private TextView textSystemNotifStatus;
    private Button btnSystemNotification;
    private ActivityResultLauncher<String> notificationPermissionLauncher;

    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_notification; }
    @Override
    protected String getToolbarTitle() { return getString(R.string.settings_notification_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);

        textNotifStatus = findViewById(R.id.textNotifStatus);
        textSystemNotifStatus = findViewById(R.id.textSystemNotifStatus);
        btnSystemNotification = findViewById(R.id.btnSystemNotification);

        notificationPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(),
            granted -> updateSystemNotificationStatus());

        MaterialSwitch switchQuickNote = findViewById(R.id.switchQuickNote);
        MaterialSwitch switchNoteReminder = findViewById(R.id.switchNoteReminder);
        FinManaApplication app = (FinManaApplication) getApplication();
        switchQuickNote.setChecked(app.getSettingsStore().get().quickNoteEnabled);
        switchNoteReminder.setChecked(app.getSettingsStore().get().noteReminderEnabled);
        switchQuickNote.setOnCheckedChangeListener((button, checked) ->
            app.getSettingsStore().saveQuickNoteEnabled(checked));
        switchNoteReminder.setOnCheckedChangeListener((button, checked) ->
            app.getSettingsStore().saveNoteReminderEnabled(checked));

        bindSwitchRow(R.id.rowQuickNote, R.id.switchQuickNote);
        bindSwitchRow(R.id.rowNoteReminder, R.id.switchNoteReminder);
        SettingsControls.disableComingSoon(findViewById(R.id.rowMoneyOnly),
            findViewById(R.id.switchMoneyOnly));
        SettingsControls.disableComingSoon(findViewById(R.id.rowSkipOtp),
            findViewById(R.id.switchSkipOtp));
        SettingsControls.disableComingSoon(findViewById(R.id.rowSkipAds),
            findViewById(R.id.switchSkipAds));
        SettingsControls.disableComingSoon(findViewById(R.id.cardNotificationSources));

        Button btnNotification = findViewById(R.id.btnNotification);
        btnNotification.setEnabled(!BuildConfig.DEMO_MODE);
        btnSystemNotification.setEnabled(!BuildConfig.DEMO_MODE);
        btnNotification.setOnClickListener(v ->
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        btnSystemNotification.setOnClickListener(v -> openSystemNotificationPermission());

        viewModel.status.observe(this, msg -> {
            if (msg != null) viewModel.clearStatus();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateNotificationStatus();
        updateSystemNotificationStatus();
    }

    private void updateNotificationStatus() {
        if (BuildConfig.DEMO_MODE) {
            textNotifStatus.setText(R.string.demo_local_only);
            return;
        }
        String pkg = getPackageName();
        String flat = Settings.Secure.getString(
            getContentResolver(), "enabled_notification_listeners");
        boolean enabled = false;
        if (flat != null) {
            for (String name : flat.split(":")) {
                android.content.ComponentName cn = android.content.ComponentName.unflattenFromString(name);
                if (cn != null && pkg.equals(cn.getPackageName())) { enabled = true; break; }
            }
        }
        textNotifStatus.setText(enabled
            ? R.string.settings_notification_read_granted
            : R.string.settings_notification_read_not_granted);
        textNotifStatus.setTextColor(ContextCompat.getColor(this,
            enabled ? R.color.color_income : R.color.warning));
    }

    private boolean hasPostNotificationPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
            || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void updateSystemNotificationStatus() {
        if (BuildConfig.DEMO_MODE) {
            textSystemNotifStatus.setText(R.string.demo_local_only);
            return;
        }
        boolean enabled = hasPostNotificationPermission()
            && NotificationManagerCompat.from(this).areNotificationsEnabled();
        textSystemNotifStatus.setText(enabled
            ? R.string.settings_notification_post_allowed
            : R.string.settings_notification_post_not_allowed);
        textSystemNotifStatus.setTextColor(ContextCompat.getColor(this,
            enabled ? R.color.color_income : R.color.warning));
        btnSystemNotification.setText(!hasPostNotificationPermission()
            ? R.string.settings_notification_grant_post
            : R.string.settings_notification_open_settings);
    }

    private void openSystemNotificationPermission() {
        if (!hasPostNotificationPermission()) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private void bindSwitchRow(int rowId, int switchId) {
        MaterialSwitch materialSwitch = findViewById(switchId);
        findViewById(rowId).setOnClickListener(v -> materialSwitch.toggle());
    }
}
