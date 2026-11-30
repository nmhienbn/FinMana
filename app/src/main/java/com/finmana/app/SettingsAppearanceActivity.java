package com.finmana.app;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.RadioGroup;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.finmana.app.data.AppSettings;
import com.finmana.app.data.SettingsStore;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;

public class SettingsAppearanceActivity extends BaseSettingsActivity {
    private SettingsStore settingsStore;
    private MaterialCardView[] themeCards;
    private MaterialCardView[] colorCards;
    private ImageView[] colorChecks;
    private final int[] themeValues = {
        AppSettings.THEME_LIGHT, AppSettings.THEME_DARK, AppSettings.THEME_SYSTEM
    };
    private final String[] colorValues = {
        AppSettings.COLOR_EMERALD, AppSettings.COLOR_BLUE,
        AppSettings.COLOR_PURPLE, AppSettings.COLOR_ORANGE
    };

    @Override
    protected int getContentLayoutId() { return R.layout.activity_settings_appearance; }
    @Override
    protected String getToolbarTitle() { return getString(R.string.settings_appearance_title); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        settingsStore = new SettingsStore(this);
        super.onCreate(savedInstanceState);

        AppSettings settings = settingsStore.get();
        themeCards = new MaterialCardView[] {
            findViewById(R.id.cardThemeLight),
            findViewById(R.id.cardThemeDark),
            findViewById(R.id.cardThemeSystem)
        };
        String[] themeLabels = {
            getString(R.string.settings_theme_light), getString(R.string.settings_theme_dark),
            getString(R.string.settings_theme_system)
        };
        for (int i = 0; i < themeCards.length; i++) {
            int index = i;
            themeCards[i].setContentDescription(themeLabels[i]);
            themeCards[i].setOnClickListener(v -> selectTheme(index));
        }
        updateThemeSelection(settings.themeMode);

        colorCards = new MaterialCardView[] {
            findViewById(R.id.cardColorGreen),
            findViewById(R.id.cardColorBlue),
            findViewById(R.id.cardColorPurple),
            findViewById(R.id.cardColorOrange)
        };
        colorChecks = new ImageView[] {
            findViewById(R.id.imageColorGreenCheck),
            findViewById(R.id.imageColorBlueCheck),
            findViewById(R.id.imageColorPurpleCheck),
            findViewById(R.id.imageColorOrangeCheck)
        };
        for (int i = 0; i < colorCards.length; i++) {
            int index = i;
            colorCards[i].setOnClickListener(v -> selectColor(index));
        }
        updateColorSelection(settings.colorSeed);

        bindLanguageSelection();
        bindSwitchRow(R.id.rowAnimation, R.id.switchAnimation);
        bindSwitchRow(R.id.rowCategoryIcon, R.id.switchCategoryIcon);
        bindSwitchRow(R.id.rowProminentBalance, R.id.switchProminentBalance);
    }

    private void selectTheme(int index) {
        if (settingsStore.get().themeMode == themeValues[index]) return;
        updateThemeSelection(themeValues[index]);
        settingsStore.saveThemeMode(themeValues[index]);
        ThemeHelper.applyNightMode(themeValues[index]);
        recreate();
    }

    private void updateThemeSelection(int selectedTheme) {
        for (int i = 0; i < themeCards.length; i++) {
            boolean selected = themeValues[i] == selectedTheme;
            MaterialCardView card = themeCards[i];
            card.setChecked(selected);
            card.setStrokeWidth(dp(selected ? 2 : 1));
            card.setStrokeColor(MaterialColors.getColor(card, selected
                ? com.google.android.material.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorOutlineVariant));
        }
    }

    private void selectColor(int index) {
        if (colorValues[index].equals(settingsStore.get().colorSeed)) return;
        updateColorSelection(colorValues[index]);
        settingsStore.saveColorSeed(colorValues[index]);
        recreate();
    }

    private void updateColorSelection(String selectedColor) {
        for (int i = 0; i < colorCards.length; i++) {
            boolean selected = colorValues[i].equals(selectedColor);
            colorCards[i].setChecked(selected);
            colorChecks[i].setVisibility(selected ? View.VISIBLE : View.GONE);
        }
    }

    private void bindLanguageSelection() {
        RadioGroup languages = findViewById(R.id.radioGroupLanguage);
        String languageTags = AppCompatDelegate.getApplicationLocales().toLanguageTags();
        languages.check(languageTags.startsWith("en") ? R.id.radioLanguageEnglish
            : languageTags.startsWith("vi") ? R.id.radioLanguageVietnamese
            : R.id.radioLanguageSystem);
        languages.setOnCheckedChangeListener((group, checkedId) -> {
            String tags = checkedId == R.id.radioLanguageEnglish ? "en"
                : checkedId == R.id.radioLanguageVietnamese ? "vi" : "";
            if (tags.equals(AppCompatDelegate.getApplicationLocales().toLanguageTags())) return;
            AppCompatDelegate.setApplicationLocales(tags.isEmpty()
                ? LocaleListCompat.getEmptyLocaleList()
                : LocaleListCompat.forLanguageTags(tags));
        });
    }

    private void bindSwitchRow(int rowId, int switchId) {
        MaterialSwitch materialSwitch = findViewById(switchId);
        findViewById(rowId).setOnClickListener(v -> materialSwitch.toggle());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
