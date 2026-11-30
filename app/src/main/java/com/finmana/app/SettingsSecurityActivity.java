package com.finmana.app;

import android.os.Bundle;
import android.widget.Toast;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.materialswitch.MaterialSwitch;

public class SettingsSecurityActivity extends BaseSettingsActivity {

    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_security; }
    @Override
    protected String getToolbarTitle() { return getString(R.string.settings_security_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        bindSwitchRow(R.id.rowFingerprint, R.id.switchFingerprint);
        bindSwitchRow(R.id.rowFaceId, R.id.switchFaceId);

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
            int idx = i;
            chip.setOnClickListener(v -> {
                for (int j = 0; j < chipGroupAuth.getChildCount(); j++) {
                    ((Chip) chipGroupAuth.getChildAt(j)).setChecked(j == idx);
                }
                Toast.makeText(this, getString(R.string.settings_auth_selected, authOptions[idx]),
                    Toast.LENGTH_SHORT).show();
            });
            chipGroupAuth.addView(chip);
        }
    }

    private void bindSwitchRow(int rowId, int switchId) {
        MaterialSwitch materialSwitch = findViewById(switchId);
        findViewById(rowId).setOnClickListener(v -> materialSwitch.toggle());
    }
}
