package com.finmana.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.finmana.app.data.AppSettings;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class SettingsFragment extends Fragment {
    private static final int REQUEST_POST_NOTIFICATIONS = 410;

    private MainViewModel viewModel;
    private MaterialCardView cardPermissionStatus;
    private View layoutPermissionWarning;
    private View layoutPermissionSuccess;
    private TextView textAccountSummary;
    private TextView textNotifSummary;
    private TextView textNotificationRowSummary;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        bindSettingRow(view, R.id.cardAccount, R.drawable.ic_account,
            R.string.settings_account_title, R.string.settings_account_signed_out);
        bindSettingRow(view, R.id.cardNotifications, R.drawable.ic_notifications,
            R.string.settings_notification_title, R.string.settings_notifications_summary);
        bindSettingRow(view, R.id.cardCategory, R.drawable.ic_category,
            R.string.settings_category_title, R.string.settings_category_summary);
        bindSettingRow(view, R.id.cardBudget, R.drawable.ic_bar_chart,
            R.string.settings_budget_row_title, R.string.settings_budget_summary);
        bindSettingRow(view, R.id.cardAI, R.drawable.ic_ai,
            R.string.settings_ai_title, R.string.settings_ai_summary);
        bindSettingRow(view, R.id.cardData, R.drawable.ic_cloud_upload,
            R.string.settings_data_title, R.string.settings_data_summary);
        bindSettingRow(view, R.id.cardRecycleBin, R.drawable.ic_recycle_bin,
            R.string.recycle_bin_title, R.string.settings_recycle_bin_summary);
        bindSettingRow(view, R.id.cardAppearance, R.drawable.ic_palette,
            R.string.settings_appearance_title, R.string.settings_appearance_description);
        bindSettingRow(view, R.id.cardSecurity, R.drawable.ic_security,
            R.string.settings_security_title, R.string.settings_security_summary);

        textAccountSummary = view.findViewById(R.id.cardAccount)
            .findViewById(R.id.textSettingDescription);
        textNotificationRowSummary = view.findViewById(R.id.cardNotifications)
            .findViewById(R.id.textSettingDescription);
        cardPermissionStatus = view.findViewById(R.id.cardPermissionStatus);
        layoutPermissionWarning = view.findViewById(R.id.layoutPermissionWarning);
        layoutPermissionSuccess = view.findViewById(R.id.layoutPermissionSuccess);
        textNotifSummary = view.findViewById(R.id.textNotifSummary);
        if (BuildConfig.DEMO_MODE) cardPermissionStatus.setVisibility(View.GONE);
        view.findViewById(R.id.buttonGrantPermission).setOnClickListener(v ->
            requestPermissionOrOpenListenerSettings());

        openOnClick(view, R.id.cardAccount, SettingsAccountActivity.class);
        openOnClick(view, R.id.cardNotifications, SettingsNotificationActivity.class);
        openOnClick(view, R.id.cardCategory, SettingsCategoryActivity.class);
        openOnClick(view, R.id.cardBudget, SettingsBudgetActivity.class);
        openOnClick(view, R.id.cardAI, SettingsAiActivity.class);
        openOnClick(view, R.id.cardData, SettingsDataActivity.class);
        openOnClick(view, R.id.cardRecycleBin, RecycleBinActivity.class);
        openOnClick(view, R.id.cardAppearance, SettingsAppearanceActivity.class);
        openOnClick(view, R.id.cardSecurity, SettingsSecurityActivity.class);

        TextView appVersion = view.findViewById(R.id.textAppVersion);
        appVersion.setText(getString(R.string.settings_app_version, BuildConfig.VERSION_NAME));
        appVersion.setOnClickListener(v -> showAboutDialog());

        viewModel.status.observe(getViewLifecycleOwner(), msg -> {
            if (msg != null) viewModel.clearStatus();
        });
    }

    private void bindSettingRow(View root, int rowId, int icon, int title, int description) {
        View row = root.findViewById(rowId);
        ((ImageView) row.findViewById(R.id.imageSettingIcon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.textSettingTitle)).setText(title);
        ((TextView) row.findViewById(R.id.textSettingDescription)).setText(description);
    }

    private void openOnClick(View root, int rowId, Class<?> destination) {
        root.findViewById(rowId).setOnClickListener(v ->
            startActivity(new Intent(requireContext(), destination)));
    }

    private void showAboutDialog() {
        new MaterialAlertDialogBuilder(requireContext())
            .setTitle("FinMana")
            .setMessage(getString(R.string.settings_about_message, BuildConfig.VERSION_NAME))
            .setPositiveButton(R.string.action_close, null)
            .show();
    }

    private void requestPermissionOrOpenListenerSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !hasPostNotificationPermission()) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                REQUEST_POST_NOTIFICATIONS);
        } else if (!NotificationManagerCompat.from(requireContext()).areNotificationsEnabled()) {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().getPackageName()));
        } else {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_POST_NOTIFICATIONS && getView() != null) updateSummaries();
    }

    @Override
    public void onResume() {
        super.onResume();
        updateSummaries();
    }

    private void updateSummaries() {
        if (getActivity() == null || textAccountSummary == null) return;
        var account = GoogleSignIn.getLastSignedInAccount(requireContext());
        textAccountSummary.setText(account != null && account.getEmail() != null
            ? account.getEmail() : getString(R.string.settings_account_signed_out));

        AppSettings settings = ((FinManaApplication) requireActivity().getApplication())
            .getSettingsStore().get();
        int themeLabel = settings.themeMode == AppSettings.THEME_DARK
            ? R.string.settings_theme_dark
            : settings.themeMode == AppSettings.THEME_LIGHT
                ? R.string.settings_theme_light : R.string.settings_theme_system;
        View appearance = requireView().findViewById(R.id.cardAppearance);
        ((TextView) appearance.findViewById(R.id.textSettingDescription)).setText(
            getString(R.string.settings_appearance_summary, getString(themeLabel)));

        boolean listenerEnabled = isNotificationListenerEnabled();
        boolean postNotificationsEnabled = hasPostNotificationPermission()
            && NotificationManagerCompat.from(requireContext()).areNotificationsEnabled();
        boolean allPermissionsGranted = listenerEnabled && postNotificationsEnabled;
        if (allPermissionsGranted) {
            textNotifSummary.setText(R.string.settings_permission_ready);
            textNotificationRowSummary.setText(R.string.settings_permission_granted_notifications);
        } else if (!listenerEnabled && !postNotificationsEnabled) {
            textNotifSummary.setText(R.string.settings_permission_read_and_post_required);
            textNotificationRowSummary.setText(R.string.settings_permission_read_and_post_required);
        } else if (!listenerEnabled) {
            textNotifSummary.setText(R.string.settings_permission_read_required);
            textNotificationRowSummary.setText(R.string.settings_permission_read_required);
        } else {
            textNotifSummary.setText(R.string.settings_permission_post_required);
            textNotificationRowSummary.setText(R.string.settings_permission_post_required);
        }

        layoutPermissionWarning.setVisibility(allPermissionsGranted ? View.GONE : View.VISIBLE);
        layoutPermissionSuccess.setVisibility(allPermissionsGranted ? View.VISIBLE : View.GONE);
        cardPermissionStatus.setCardBackgroundColor(ContextCompat.getColor(requireContext(),
            allPermissionsGranted ? R.color.incomeContainer : R.color.warningContainer));
    }

    private boolean hasPostNotificationPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
            || ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isNotificationListenerEnabled() {
        if (getContext() == null) return false;
        String pkg = getContext().getPackageName();
        String flat = Settings.Secure.getString(getContext().getContentResolver(),
            "enabled_notification_listeners");
        if (flat == null) return false;
        for (String name : flat.split(":")) {
            android.content.ComponentName cn = android.content.ComponentName.unflattenFromString(name);
            if (cn != null && pkg.equals(cn.getPackageName())) return true;
        }
        return false;
    }
}
