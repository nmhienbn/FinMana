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
            "Tài khoản & đồng bộ", "Chưa đăng nhập");
        bindSettingRow(view, R.id.cardNotifications, R.drawable.ic_notifications,
            "Thông báo", "Ghi chú nhanh, nhắc nhở và bộ lọc");
        bindSettingRow(view, R.id.cardCategory, R.drawable.ic_category,
            "Danh mục", "Thêm, xóa nhãn phân loại");
        bindSettingRow(view, R.id.cardBudget, R.drawable.ic_bar_chart,
            "Ngân sách", "Hạn mức chi tiêu theo danh mục");
        bindSettingRow(view, R.id.cardAI, R.drawable.ic_ai,
            "AI & tự động phân loại", "Phân loại giao dịch thông minh");
        bindSettingRow(view, R.id.cardData, R.drawable.ic_cloud_upload,
            "Dữ liệu & sao lưu", "Xuất, sao lưu và khôi phục dữ liệu");
        bindSettingRow(view, R.id.cardRecycleBin, R.drawable.ic_recycle_bin,
            "Thùng rác", "Khôi phục giao dịch đã xóa trong 30 ngày");
        bindSettingRow(view, R.id.cardAppearance, R.drawable.ic_palette,
            "Giao diện", "Màu sắc và chế độ sáng tối");
        bindSettingRow(view, R.id.cardSecurity, R.drawable.ic_security,
            "Bảo mật", "Khóa ứng dụng và xác thực");

        textAccountSummary = view.findViewById(R.id.cardAccount)
            .findViewById(R.id.textSettingDescription);
        textNotificationRowSummary = view.findViewById(R.id.cardNotifications)
            .findViewById(R.id.textSettingDescription);
        cardPermissionStatus = view.findViewById(R.id.cardPermissionStatus);
        layoutPermissionWarning = view.findViewById(R.id.layoutPermissionWarning);
        layoutPermissionSuccess = view.findViewById(R.id.layoutPermissionSuccess);
        textNotifSummary = view.findViewById(R.id.textNotifSummary);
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
        appVersion.setText("FinMana · Phiên bản " + BuildConfig.VERSION_NAME);
        appVersion.setOnClickListener(v -> showAboutDialog());

        viewModel.status.observe(getViewLifecycleOwner(), msg -> {
            if (msg != null) viewModel.clearStatus();
        });
    }

    private void bindSettingRow(View root, int rowId, int icon, String title, String description) {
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
            .setMessage("Ứng dụng quản lý thu chi từ thông báo biến động số dư.\nPhiên bản "
                + BuildConfig.VERSION_NAME)
            .setPositiveButton("Đóng", null)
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
            ? account.getEmail() : "Chưa đăng nhập");

        AppSettings settings = ((FinManaApplication) requireActivity().getApplication())
            .getSettingsStore().get();
        String theme = settings.themeMode == AppSettings.THEME_DARK ? "Tối"
            : settings.themeMode == AppSettings.THEME_LIGHT ? "Sáng" : "Theo hệ thống";
        View appearance = requireView().findViewById(R.id.cardAppearance);
        ((TextView) appearance.findViewById(R.id.textSettingDescription)).setText(
            theme + " · Tùy chọn màu và hiển thị");

        boolean listenerEnabled = isNotificationListenerEnabled();
        boolean postNotificationsEnabled = hasPostNotificationPermission()
            && NotificationManagerCompat.from(requireContext()).areNotificationsEnabled();
        boolean allPermissionsGranted = listenerEnabled && postNotificationsEnabled;
        if (allPermissionsGranted) {
            textNotifSummary.setText("Đã cấp đủ quyền · Sẵn sàng ghi nhận giao dịch");
            textNotificationRowSummary.setText("Đã cấp quyền · Tùy chỉnh thông báo");
        } else if (!listenerEnabled && !postNotificationsEnabled) {
            textNotifSummary.setText("Cần cấp quyền đọc và đăng thông báo");
            textNotificationRowSummary.setText("Cần cấp quyền đọc và đăng thông báo");
        } else if (!listenerEnabled) {
            textNotifSummary.setText("Cần cấp quyền đọc thông báo");
            textNotificationRowSummary.setText("Cần cấp quyền đọc thông báo");
        } else {
            textNotifSummary.setText("Cần cấp quyền đăng thông báo");
            textNotificationRowSummary.setText("Cần cấp quyền đăng thông báo");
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
