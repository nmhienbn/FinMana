package com.finmana.app;

import android.content.Intent;
import android.os.Bundle;

public class SettingsDataActivity extends BaseSettingsActivity {
    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_data; }
    @Override
    protected String getToolbarTitle() { return getString(R.string.settings_import_export_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        findViewById(R.id.cardImportStatement).setOnClickListener(v ->
            startActivity(new Intent(this, ImportStatementActivity.class)));

        SettingsControls.disableComingSoon(findViewById(R.id.btnExportExcel));
        SettingsControls.disableComingSoon(findViewById(R.id.btnExportSheets));
        SettingsControls.disableComingSoon(findViewById(R.id.btnExportCsv));
    }
}
