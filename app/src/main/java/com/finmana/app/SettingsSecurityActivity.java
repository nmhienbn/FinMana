package com.finmana.app;

import android.os.Bundle;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

public class SettingsSecurityActivity extends BaseSettingsActivity {
    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_security; }
    @Override
    protected String getToolbarTitle() { return getString(R.string.settings_security_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SettingsControls.disableComingSoon(findViewById(R.id.rowFingerprint),
            findViewById(R.id.switchFingerprint));
        SettingsControls.disableComingSoon(findViewById(R.id.rowFaceId),
            findViewById(R.id.switchFaceId));

        ChipGroup chipGroupAuth = findViewById(R.id.chipGroupAuth);
        String[] authOptions = {
            getString(R.string.settings_auth_every_open),
            getString(R.string.settings_auth_after_5_minutes),
            getString(R.string.settings_auth_after_30_minutes)
        };
        for (int i = 0; i < authOptions.length; i++) {
            Chip chip = new Chip(this);
            chip.setText(authOptions[i]);
            chip.setCheckable(true);
            chip.setChecked(i == 1);
            chipGroupAuth.addView(chip);
        }
        SettingsControls.disableComingSoon(chipGroupAuth);
    }
}
