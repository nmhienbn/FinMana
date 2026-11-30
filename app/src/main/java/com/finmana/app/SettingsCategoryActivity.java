package com.finmana.app;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.finmana.app.data.Category;
import com.finmana.app.data.TransactionType;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;

import java.text.Normalizer;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Searchable category grid with add, edit, merge and safe-delete actions. */
public class SettingsCategoryActivity extends AppCompatActivity implements CategoryEditSheet.Listener {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<Category> categories = new ArrayList<>();
    private Map<String, Integer> usageCounts = Collections.emptyMap();
    private Map<String, Long> monthExpenses = Collections.emptyMap();

    private FinManaApplication app;
    private CategoryAdapter adapter;
    private TextInputEditText search;
    private ChipGroup filters;
    private TextView categoryCount;
    private View empty;
    private ExtendedFloatingActionButton addButton;
    private int generation;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        setTheme(ThemeHelper.getSettingsThemeResId(this));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings_category);
        app = (FinManaApplication) getApplication();

        MaterialToolbar toolbar = findViewById(R.id.toolbarCategories);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        search = findViewById(R.id.editCategorySearch);
        filters = findViewById(R.id.chipGroupCategoryFilter);
        categoryCount = findViewById(R.id.textCategoryCount);
        empty = findViewById(R.id.layoutCategoryEmpty);
        addButton = findViewById(R.id.fabAddCategory);
        addButton.setOnClickListener(v -> showEditor(null, 0));

        RecyclerView recycler = findViewById(R.id.recyclerCategories);
        // One column on phones so the transaction count and month total both fit; tablets get two.
        int columns = getResources().getConfiguration().screenWidthDp >= 600 ? 2 : 1;
        recycler.setLayoutManager(new GridLayoutManager(this, columns));
        adapter = new CategoryAdapter(this::showEditor);
        recycler.setAdapter(adapter);
        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@androidx.annotation.NonNull RecyclerView recyclerView,
                                   int dx, int dy) {
                if (dy > 4) addButton.shrink();
                else if (dy < -4) addButton.extend();
            }
        });
        int fabClearance = Math.round(24 * getResources().getDisplayMetrics().density);
        addButton.post(() -> recycler.setPadding(recycler.getPaddingLeft(), recycler.getPaddingTop(),
            recycler.getPaddingRight(), addButton.getHeight() + fabClearance));

        filters.check(R.id.chipCategoryAll);
        filters.setOnCheckedStateChangeListener((group, checkedIds) -> render());
        search.addTextChangedListener(new SimpleWatcher());
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.categoriesRoot),
            (view, windowInsets) -> {
                Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
                view.setPadding(view.getPaddingLeft(), bars.top, view.getPaddingRight(),
                    Math.max(bars.bottom, ime.bottom));
                return windowInsets;
            });
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        final int requested = ++generation;
        executor.execute(() -> {
            try {
                List<Category> loaded = app.getRepository().getAllCategories();
                Map<String, Integer> counts = app.getRepository().categoryUsageCounts();
                Map<String, Long> expenses = app.getRepository().categoryMonthExpense(YearMonth.now());
                runOnUiThread(() -> {
                    if (requested != generation || isFinishing() || isDestroyed()) return;
                    categories.clear();
                    categories.addAll(loaded);
                    usageCounts = counts == null ? Collections.emptyMap() : new HashMap<>(counts);
                    monthExpenses = expenses == null ? Collections.emptyMap() : new HashMap<>(expenses);
                    render();
                });
            } catch (RuntimeException error) {
                runOnUiThread(() -> {
                    if (requested == generation && !isFinishing() && !isDestroyed()) {
                        showMessage(R.string.category_load_error);
                    }
                });
            }
        });
    }

    private void render() {
        if (adapter == null) return;
        String query = normalize(search.getText() == null ? "" : search.getText().toString());
        List<String> visibleNames = new ArrayList<>();
        Map<String, CategoryAdapter.Entry> entriesByName = new HashMap<>();
        for (Category category : categories) {
            if (!matchesFilter(category)) continue;
            String canonical = normalize(category.name);
            String localized = normalize(DisplayLabels.category(this, category.name));
            if (!query.isEmpty() && !canonical.contains(query) && !localized.contains(query)) continue;
            int count = getCount(usageCounts, category.name);
            long amount = monthExpenses.getOrDefault(category.name, 0L);
            visibleNames.add(category.name);
            entriesByName.put(category.name.trim(), new CategoryAdapter.Entry(category, count, amount));
        }
        List<CategoryAdapter.Entry> visible = new ArrayList<>();
        for (String name : CategoryDropdown.sortedNames(this, visibleNames)) {
            visible.add(entriesByName.get(name));
        }
        adapter.submit(visible);
        categoryCount.setText(getResources().getQuantityString(
            R.plurals.category_count, visible.size(), visible.size()));
        empty.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private boolean matchesFilter(Category category) {
        if (filters.getCheckedChipId() == R.id.chipCategoryExpense) {
            return category.appliesTo(TransactionType.EXPENSE);
        }
        if (filters.getCheckedChipId() == R.id.chipCategoryIncome) {
            return category.appliesTo(TransactionType.INCOME);
        }
        return true;
    }

    private void showEditor(@Nullable Category category, int usageCount) {
        ArrayList<String> names = new ArrayList<>();
        for (Category item : categories) names.add(item.name);
        CategoryEditSheet.newInstance(category, usageCount, names)
            .show(getSupportFragmentManager(), "category_edit");
    }

    private static int getCount(Map<String, Integer> counts, String name) {
        Integer exact = counts.get(name);
        if (exact != null) return exact;
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name) && entry.getValue() != null) {
                return entry.getValue();
            }
        }
        return 0;
    }

    private static String normalize(String value) {
        String decomposed = Normalizer.normalize(value.trim().toLowerCase(Locale.ROOT),
            Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").replace('đ', 'd');
    }

    @Override
    public void onCategoryChanged() {
        showMessage(R.string.category_saved);
        reload();
    }

    private void showMessage(int message) {
        Snackbar.make(findViewById(R.id.categoriesRoot), message, Snackbar.LENGTH_SHORT)
            .setAnchorView(addButton).show();
    }

    @Override
    protected void onDestroy() {
        generation++;
        executor.shutdownNow();
        super.onDestroy();
    }

    private final class SimpleWatcher implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        @Override public void afterTextChanged(Editable s) { render(); }
    }
}
