package com.finmana.app;

import android.os.Bundle;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;

public abstract class BaseSettingsActivity extends AppCompatActivity {
    protected abstract int getContentLayoutId();
    protected abstract String getToolbarTitle();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        setTheme(ThemeHelper.getSettingsThemeResId(this));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings_base);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(getToolbarTitle());
        toolbar.setNavigationContentDescription(R.string.action_back);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        ViewGroup contentSlot = findViewById(R.id.settingsContent);
        getLayoutInflater().inflate(getContentLayoutId(), contentSlot, true);
    }
}
