package com.finmana.app;

import android.os.Bundle;
import android.view.MenuItem;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;

public class RecycleBinActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        setTheme(ThemeHelper.getSettingsThemeResId(this));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings_base);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(R.string.recycle_bin_title);
        toolbar.setNavigationContentDescription(R.string.action_back);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        toolbar.inflateMenu(R.menu.recycle_bin_menu);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() != R.id.action_empty_recycle_bin) return false;
            RecycleBinFragment fragment = (RecycleBinFragment) getSupportFragmentManager()
                .findFragmentByTag("recycle_bin");
            if (fragment != null) fragment.confirmEmptyRecycleBin();
            return true;
        });

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                .replace(R.id.settingsContent, new RecycleBinFragment(), "recycle_bin")
                .commit();
        }
    }

    void setRecycleBinEmpty(boolean empty) {
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        MenuItem item = toolbar.getMenu().findItem(R.id.action_empty_recycle_bin);
        if (item != null) item.setEnabled(!empty);
    }
}
