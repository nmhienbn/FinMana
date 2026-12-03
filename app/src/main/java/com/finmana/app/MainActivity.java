package com.finmana.app;

import android.Manifest;
import android.content.Context;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.os.BundleCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.finmana.app.data.TransactionQuery;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class MainActivity extends AppCompatActivity {
    private static final String TAG_DASHBOARD = "tab_dashboard";
    private static final String TAG_TRANSACTIONS = "tab_transactions";
    private static final String TAG_BUDGET = "tab_budget";
    private static final String TAG_SETTINGS = "tab_settings";
    private static final String STATE_SELECTED_TAB = "selected_tab";
    private static final String EXTRA_TRANSACTION_QUERY = "transaction_query";

    private DashboardFragment dashboardFragment;
    private TransactionsFragment transactionsFragment;
    private BudgetFragment budgetFragment;
    private SettingsFragment settingsFragment;
    private BottomNavigationView bottomNavigation;
    private int selectedTabId = R.id.nav_dashboard;
    private int appliedThemeResId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        appliedThemeResId = ThemeHelper.getThemeResId(this);
        setTheme(appliedThemeResId);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        View root = findViewById(R.id.mainRoot);
        View container = findViewById(R.id.fragmentContainer);
        bottomNavigation = findViewById(R.id.bottomNavigation);
        bottomNavigation.setPadding(bottomNavigation.getPaddingLeft(), bottomNavigation.getPaddingTop(),
            bottomNavigation.getPaddingRight(), 0);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            container.setPadding(0, bars.top, 0, 0);
            // The navigation surface owns the bottom inset, including its background.
            bottomNavigation.setPadding(bottomNavigation.getPaddingLeft(), bottomNavigation.getPaddingTop(),
                bottomNavigation.getPaddingRight(), bars.bottom);
            return windowInsets;
        });

        FragmentManager fragmentManager = getSupportFragmentManager();
        dashboardFragment = (DashboardFragment) fragmentManager.findFragmentByTag(TAG_DASHBOARD);
        transactionsFragment = (TransactionsFragment) fragmentManager.findFragmentByTag(TAG_TRANSACTIONS);
        budgetFragment = (BudgetFragment) fragmentManager.findFragmentByTag(TAG_BUDGET);
        settingsFragment = (SettingsFragment) fragmentManager.findFragmentByTag(TAG_SETTINGS);

        FragmentTransaction addTransaction = fragmentManager.beginTransaction();
        if (dashboardFragment == null) {
            dashboardFragment = new DashboardFragment();
            addTransaction.add(R.id.fragmentContainer, dashboardFragment, TAG_DASHBOARD);
        }
        if (transactionsFragment == null) {
            transactionsFragment = new TransactionsFragment();
            addTransaction.add(R.id.fragmentContainer, transactionsFragment, TAG_TRANSACTIONS);
        }
        if (budgetFragment == null) {
            budgetFragment = new BudgetFragment();
            addTransaction.add(R.id.fragmentContainer, budgetFragment, TAG_BUDGET);
        }
        if (settingsFragment == null) {
            settingsFragment = new SettingsFragment();
            addTransaction.add(R.id.fragmentContainer, settingsFragment, TAG_SETTINGS);
        }
        addTransaction.commitNow();

        bottomNavigation.setOnItemSelectedListener(item -> {
            showTab(item.getItemId());
            return true;
        });

        selectedTabId = savedInstanceState == null
            ? R.id.nav_dashboard
            : savedInstanceState.getInt(STATE_SELECTED_TAB, R.id.nav_dashboard);
        bottomNavigation.setSelectedItemId(selectedTabId);
        showTab(selectedTabId);
        handleNavigationIntent(getIntent());
        requestNotificationPermission();
    }

    private void showTab(int itemId) {
        Fragment target;
        if (itemId == R.id.nav_transactions) {
            target = transactionsFragment;
        } else if (itemId == R.id.nav_budget) {
            target = budgetFragment;
        } else if (itemId == R.id.nav_settings) {
            target = settingsFragment;
        } else {
            itemId = R.id.nav_dashboard;
            target = dashboardFragment;
        }
        selectedTabId = itemId;
        getSupportFragmentManager().beginTransaction()
            .setReorderingAllowed(true)
            .hide(dashboardFragment)
            .hide(transactionsFragment)
            .hide(budgetFragment)
            .hide(settingsFragment)
            .show(target)
            .commit();
    }

    @NonNull
    public static Intent transactionsIntent(@NonNull Context context,
                                            @NonNull TransactionQuery query) {
        return new Intent(context, MainActivity.class)
            .putExtra(EXTRA_TRANSACTION_QUERY, query)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    public void openTransactions(@NonNull TransactionQuery query) {
        transactionsFragment.showQuery(query);
        openTransactions();
    }

    public void openTransactions() {
        if (bottomNavigation.getSelectedItemId() == R.id.nav_transactions) {
            showTab(R.id.nav_transactions);
        } else {
            bottomNavigation.setSelectedItemId(R.id.nav_transactions);
        }
    }

    public void openUncategorizedTransactions() {
        openUncategorizedTransactions(TransactionQuery.allTime());
    }

    public void openUncategorizedTransactions(@NonNull TransactionQuery query) {
        transactionsFragment.showUncategorizedFilter(query);
        openTransactions();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt(STATE_SELECTED_TAB, selectedTabId);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleNavigationIntent(intent);
    }

    private void handleNavigationIntent(Intent intent) {
        if (intent == null) return;
        TransactionQuery query = null;
        try {
            // MainActivity is exported: a malformed extra from another app must not crash us.
            query = intent.getExtras() == null ? null
                : BundleCompat.getSerializable(intent.getExtras(), EXTRA_TRANSACTION_QUERY,
                    TransactionQuery.class);
        } catch (RuntimeException ignored) {
            query = null;
        }
        if (query != null) {
            openTransactions(query);
        } else {
            String tab = intent.getStringExtra("open_tab");
            if ("budget".equals(tab)) {
                bottomNavigation.setSelectedItemId(R.id.nav_budget);
            } else if ("transactions".equals(tab)) {
                String filter = intent.getStringExtra("filter");
                if ("missing_note".equals(filter) || "uncategorized".equals(filter)) {
                    openUncategorizedTransactions();
                } else {
                    bottomNavigation.setSelectedItemId(R.id.nav_transactions);
                }
            }
        }
        intent.removeExtra("open_tab");
        intent.removeExtra("filter");
        intent.removeExtra(EXTRA_TRANSACTION_QUERY);
    }

    private void requestNotificationPermission() {
        if (BuildConfig.DEMO_MODE) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (appliedThemeResId != ThemeHelper.getThemeResId(this)) {
            recreate();
            return;
        }
        if (!BuildConfig.DEMO_MODE && !isNotificationListenerEnabled()) {
            new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.main_notification_permission_title)
                .setMessage(R.string.main_notification_permission_message)
                .setPositiveButton(R.string.action_grant_permission, (dialog, which) ->
                    startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
                .setNegativeButton(R.string.main_action_later, null)
                .setCancelable(false)
                .show();
        }
    }

    private boolean isNotificationListenerEnabled() {
        String pkg = getPackageName();
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        if (TextUtils.isEmpty(flat)) return false;
        String[] names = flat.split(":");
        for (String name : names) {
            ComponentName cn = ComponentName.unflattenFromString(name);
            if (cn != null && pkg.equals(cn.getPackageName())) return true;
        }
        return false;
    }
}
