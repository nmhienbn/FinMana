package com.finmana.app;

import android.os.Bundle;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.lifecycle.ViewModelProvider;

import com.finmana.app.data.Category;
import com.finmana.app.data.ExcludedApp;
import com.finmana.app.data.ExcludedAppDao;
import com.finmana.app.data.TransactionType;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SettingsAiActivity extends BaseSettingsActivity {
    private MainViewModel viewModel;
    private TextInputEditText editApiUrl, editApiKey;
    private AutoCompleteTextView spinnerModel;
    private Button btnFetchModels;
    private ChipGroup chipGroupExcluded;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_ai; }
    @Override
    protected String getToolbarTitle() { return "AI & tự động phân loại"; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);

        editApiUrl = findViewById(R.id.editApiUrl);
        editApiKey = findViewById(R.id.editApiKey);
        spinnerModel = findViewById(R.id.spinnerModel);
        btnFetchModels = findViewById(R.id.btnFetchModels);
        chipGroupExcluded = findViewById(R.id.chipGroupExcluded);

        ChipGroup chipGroupProvider = findViewById(R.id.chipGroupProvider);
        String[] providers = {"OpenAI", "Gemini", "OpenAI Compatible"};
        for (String p : providers) {
            Chip chip = new Chip(this);
            chip.setText(p);
            chip.setCheckable(true);
            chipGroupProvider.addView(chip);
        }

        btnFetchModels.setOnClickListener(v -> fetchModels());
        bindSwitchRow(R.id.rowAiEnabled, R.id.switchAiEnabled);

        Button btnSaveAi = findViewById(R.id.btnSaveAi);
        btnSaveAi.setOnClickListener(v -> {
            String url = getText(editApiUrl);
            String key = getText(editApiKey);
            String model = getText(spinnerModel);
            viewModel.saveAi(url, key, model);
            Toast.makeText(this, "Đã lưu cấu hình AI", Toast.LENGTH_SHORT).show();
        });

        Button btnTestAi = findViewById(R.id.btnTestAi);
        btnTestAi.setOnClickListener(v ->
            Toast.makeText(this, "Đang test kết nối...", Toast.LENGTH_SHORT).show());

        Button btnAddExcluded = findViewById(R.id.btnAddExcluded);
        btnAddExcluded.setOnClickListener(v -> showAddExcludedDialog());

        viewModel.settings.observe(this, settings -> {
            editApiUrl.setText(settings.apiUrl);
            editApiKey.setText(settings.apiKey);
            spinnerModel.setText(settings.aiModel, false);
        });

        viewModel.excludedApps.observe(this, this::renderExcludedApps);

        viewModel.status.observe(this, msg -> {
            if (msg != null) viewModel.clearStatus();
        });
    }

    private void bindSwitchRow(int rowId, int switchId) {
        MaterialSwitch materialSwitch = findViewById(switchId);
        findViewById(rowId).setOnClickListener(v -> materialSwitch.toggle());
    }

    private void renderExcludedApps(List<ExcludedApp> apps) {
        if (apps == null) return;
        chipGroupExcluded.removeAllViews();
        for (ExcludedApp app : apps) {
            Chip chip = new Chip(this);
            chip.setText(app.appName);
            chip.setCloseIconVisible(true);
            chip.setCloseIconContentDescription("Bỏ loại trừ " + app.appName);
            chip.setOnCloseIconClickListener(v -> viewModel.removeExcludedApp(app.packageName));
            chipGroupExcluded.addView(chip);
        }
    }

    private void showAddExcludedDialog() {
        executor.execute(() -> {
            List<ExcludedAppDao.SourceAppInfo> known = viewModel.getKnownApps();
            if (isDestroyed()) return;
            runOnUiThread(() -> {
                String[] items = new String[known.size()];
                boolean[] checked = new boolean[known.size()];
                for (int i = 0; i < known.size(); i++) {
                    items[i] = known.get(i).sourceName;
                    checked[i] = false;
                }
                if (items.length == 0) {
                    Toast.makeText(this, "Chưa có ứng dụng nào gửi thông báo", Toast.LENGTH_SHORT).show();
                    return;
                }
                new MaterialAlertDialogBuilder(this)
                    .setTitle("Chọn ứng dụng loại trừ")
                    .setMultiChoiceItems(items, checked, (d, which, isChecked) -> {})
                    .setPositiveButton("Loại trừ", (d, w) -> {
                        for (int i = 0; i < known.size(); i++) {
                            if (checked[i]) {
                                viewModel.addExcludedApp(known.get(i).sourcePackage, known.get(i).sourceName);
                            }
                        }
                    })
                    .setNegativeButton("Hủy", null)
                    .show();
            });
        });
    }

    private void fetchModels() {
        String url = getText(editApiUrl);
        String key = getText(editApiKey);
        if (url.isEmpty() || key.isEmpty()) {
            Toast.makeText(this, "Nhập API URL và API Key trước", Toast.LENGTH_SHORT).show();
            return;
        }
        btnFetchModels.setEnabled(false);
        btnFetchModels.setText("Đang tải...");
        executor.execute(() -> {
            var aiParser = ((FinManaApplication) getApplication()).getAiParser();
            List<String> models = aiParser.fetchModels(url, key);
            if (isDestroyed()) return;
            runOnUiThread(() -> {
                btnFetchModels.setEnabled(true);
                btnFetchModels.setText("Lấy danh sách model");
                if (models == null || models.isEmpty()) {
                    Toast.makeText(this, "Không lấy được danh sách model", Toast.LENGTH_SHORT).show();
                    return;
                }
                NonFilteringArrayAdapter<String> adapter = new NonFilteringArrayAdapter<>(this,
                    android.R.layout.simple_dropdown_item_1line, models);
                spinnerModel.setAdapter(adapter);
                if (spinnerModel.getText().toString().isEmpty() && !models.isEmpty()) {
                    spinnerModel.setText(models.get(0), false);
                }
                spinnerModel.showDropDown();
            });
        });
    }

    private String getText(TextView tv) {
        CharSequence cs = tv.getText();
        return cs != null ? cs.toString().trim() : "";
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}
