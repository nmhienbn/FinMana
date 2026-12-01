package com.finmana.app;

import android.app.Application;
import android.content.Context;
import android.util.Log;

import com.finmana.app.data.AppDatabase;
import com.finmana.app.data.Category;
import com.finmana.app.data.CategoryDao;
import com.finmana.app.data.SettingsStore;
import com.finmana.app.data.TransactionRepository;
import com.finmana.app.google.GoogleSheetsSync;
import com.finmana.app.notification.BudgetAlertNotifier;
import com.finmana.app.notification.NoteReminderWorker;
import com.finmana.app.notification.QuickNoteNotifier;
import com.finmana.app.parser.AiParser;
import com.finmana.app.parser.BalanceParser;

import java.util.Arrays;
import java.util.List;

public class FinManaApplication extends Application {
    private AppDatabase database;
    private SettingsStore settingsStore;
    private AiParser aiParser;
    private BalanceParser balanceParser;
    private GoogleSheetsSync sheetsSync;
    private TransactionRepository repository;

    public AppDatabase getDatabase() {
        if (database == null) database = AppDatabase.create(this);
        return database;
    }

    public SettingsStore getSettingsStore() {
        if (settingsStore == null) settingsStore = new SettingsStore(this);
        return settingsStore;
    }

    public AiParser getAiParser() {
        if (aiParser == null) aiParser = new AiParser(getSettingsStore());
        return aiParser;
    }

    public BalanceParser getBalanceParser() {
        if (balanceParser == null)
            balanceParser = new BalanceParser(getDatabase().patternDao(), getAiParser());
        return balanceParser;
    }

    public GoogleSheetsSync getSheetsSync() {
        if (sheetsSync == null)
            sheetsSync = new GoogleSheetsSync(this, getSettingsStore());
        return sheetsSync;
    }

    public TransactionRepository getRepository() {
        if (repository == null)
            repository = new TransactionRepository(
                getDatabase().transactionDao(), getDatabase().categoryDao(),
                getDatabase().modelV2Dao(), getBalanceParser(), getSheetsSync(),
                new QuickNoteNotifier(this, getDatabase().transactionDao(),
                    getDatabase().categoryDao(), getSettingsStore()),
                new BudgetAlertNotifier(this, getDatabase().budgetDao(),
                    getDatabase().transactionDao()));
        return repository;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ThemeHelper.applyTheme(this);
        seedCategoriesIfNeeded();
        if (BuildConfig.DEMO_MODE) {
            seedDemoData();
            return;
        }
        new Thread(() -> {
            TransactionRepository repository = getRepository();
            repository.migrateCategoryIcons();
            repository.ensureUsedCategoriesExist();
            repository.rebuildModelV2();
        }, "finmana-category-backfill").start();
        QuickNoteNotifier.createNotificationChannel(this);
        NoteReminderWorker.createNotificationChannel(this);
        BudgetAlertNotifier.createNotificationChannel(this);
        NoteReminderWorker.schedule(this);
    }

    private void seedDemoData() {
        try {
            Class.forName("com.finmana.app.demo.DemoDataSeeder")
                .getMethod("seed", Context.class).invoke(null, this);
        } catch (ReflectiveOperationException e) {
            Log.e("FinMana-Demo", "Unable to seed demo data", e);
            throw new IllegalStateException("Demo data seeder is unavailable", e);
        }
    }

    private void seedCategoriesIfNeeded() {
        CategoryDao dao = getDatabase().categoryDao();
        if (getSharedPreferences("seed", MODE_PRIVATE).getBoolean("categories_v2", false)
                && !dao.getAllList().isEmpty()) return;
        List<Category> defaults = Arrays.asList(
            new Category("Lương"),
            new Category("Thưởng"),
            new Category("Đầu tư"),
            new Category("Bán hàng"),
            new Category("Thu hộ"),
            new Category("Khác (thu)"),
            new Category("Ăn uống"),
            new Category("Đi lại"),
            new Category("Mua sắm"),
            new Category("Giải trí"),
            new Category("Sức khỏe"),
            new Category("Giáo dục"),
            new Category("Hóa đơn"),
            new Category("Nhà cửa"),
            new Category("Chi hộ"),
            new Category("Chưa phân loại"),
            new Category("Khác (chi)")
        );
        dao.insertAll(defaults);
        getSharedPreferences("seed", MODE_PRIVATE).edit()
            .putBoolean("categories_v2", true).apply();
    }
}
