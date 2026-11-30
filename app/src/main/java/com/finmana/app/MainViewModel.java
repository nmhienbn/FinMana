package com.finmana.app;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.work.WorkInfo;

import com.finmana.app.data.AppSettings;
import com.finmana.app.data.Budget;
import com.finmana.app.data.Category;
import com.finmana.app.data.ExcludedApp;
import com.finmana.app.data.ExcludedAppDao;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionRepository;
import com.finmana.app.data.TransactionType;
import com.finmana.app.sync.SyncScheduler;
import com.finmana.app.sync.SyncWorker;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainViewModel extends AndroidViewModel {
    private final FinManaApplication app;
    private final Context context;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);

    public final LiveData<List<MoneyTransaction>> activeTransactions;
    public final LiveData<List<MoneyTransaction>> deletedTransactions;
    public final LiveData<List<MoneyTransaction>> deletedParts;
    public final LiveData<List<Category>> categories;
    public final LiveData<List<Budget>> budgets;
    public final LiveData<List<ExcludedApp>> excludedApps;
    public final LiveData<AppSettings> settings;
    public final MutableLiveData<String> status = new MutableLiveData<>();
    public final MediatorLiveData<SyncState> syncState = new MediatorLiveData<>();

    public static class SyncState {
        public final boolean syncing;
        public final int step;
        public final int totalSteps;
        public final String message;

        public SyncState(boolean syncing, int step, int totalSteps, String message) {
            this.syncing = syncing;
            this.step = step;
            this.totalSteps = totalSteps;
            this.message = message;
        }

        public static SyncState idle() {
            return new SyncState(false, 0, 0, "");
        }

        public static SyncState running(int step, int totalSteps, String message) {
            return new SyncState(true, step, totalSteps, message);
        }

        public static SyncState done(String message) {
            return new SyncState(false, 0, 0, message);
        }
    }

    public MainViewModel(@NonNull Application application) {
        super(application);
        app = (FinManaApplication) application;
        context = application.getApplicationContext();
        activeTransactions = app.getRepository().getActiveTransactions();
        deletedTransactions = app.getRepository().getDeletedTransactions();
        deletedParts = app.getRepository().getDeletedParts();
        categories = app.getRepository().getCategories();
        budgets = app.getDatabase().budgetDao().observeAll();
        excludedApps = app.getDatabase().excludedAppDao().observeAll();
        settings = app.getSettingsStore().liveData;
        syncState.setValue(SyncState.idle());
        syncState.addSource(SyncScheduler.observe(application), workInfos -> {
            if (workInfos == null || workInfos.isEmpty()) return;
            WorkInfo selected = workInfos.get(workInfos.size() - 1);
            for (WorkInfo info : workInfos) {
                if (!info.getState().isFinished()) selected = info;
            }
            WorkInfo.State state = selected.getState();
            if (state == WorkInfo.State.ENQUEUED || state == WorkInfo.State.BLOCKED) {
                String waitingMessage = AppLocale.localizedContext(context).getString(selected.getRunAttemptCount() > 0
                    ? R.string.sync_waiting_retry : R.string.sync_waiting_queue);
                syncState.setValue(SyncState.running(0, 0, waitingMessage));
            } else if (state == WorkInfo.State.RUNNING) {
                int step = selected.getProgress().getInt(SyncWorker.KEY_STEP, 0);
                int total = selected.getProgress().getInt(SyncWorker.KEY_TOTAL, 0);
                String message = selected.getProgress().getString(SyncWorker.KEY_MESSAGE);
                syncState.setValue(SyncState.running(step, total,
                    message == null ? AppLocale.localizedContext(context).getString(R.string.sync_in_progress) : message));
            } else if (state == WorkInfo.State.SUCCEEDED) {
                String summary = selected.getOutputData().getString(SyncWorker.KEY_SUMMARY);
                syncState.setValue(SyncState.done(summary == null
                    ? AppLocale.localizedContext(context).getString(R.string.sync_completed) : summary));
            } else if (state == WorkInfo.State.FAILED) {
                String error = selected.getOutputData().getString(SyncWorker.KEY_ERROR);
                String detail = error == null ? AppLocale.localizedContext(context).getString(R.string.sync_try_again) : error;
                syncState.setValue(SyncState.done(AppLocale.localizedContext(context).getString(R.string.sync_failed, detail)));
            }
        });
    }

    public boolean isSyncing() {
        SyncState s = syncState.getValue();
        return s != null && s.syncing;
    }

    public void update(MoneyTransaction transaction, String note, String category) {
        executor.execute(() -> {
            transaction.note = note.trim();
            transaction.category = category.trim();
            app.getRepository().update(transaction);
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_transaction_updated));
        });
    }

    public void updateFinancialDetails(MoneyTransaction transaction, String note, String category,
                                       long advancedAmount, String debtParty,
                                       String reimbursementForSyncId, boolean internalTransfer,
                                       String accountFrom, String accountTo) {
        executor.execute(() -> {
            app.getRepository().updateFinancialDetails(transaction, note, category,
                advancedAmount, debtParty, reimbursementForSyncId,
                internalTransfer, accountFrom, accountTo);
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_transaction_debt_updated));
        });
    }

    public void applyRepayment(long transactionId,
                               com.finmana.app.data.RepaymentAllocator.Result allocation) {
        executor.execute(() -> {
            app.getRepository().applyRepayment(transactionId, allocation);
            status.postValue(AppLocale.localizedContext(context).getString(
                R.string.repayment_applied));
        });
    }

    public void softDelete(MoneyTransaction transaction) {
        executor.execute(() -> {
            app.getRepository().softDelete(transaction.id);
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_moved_to_trash));
        });
    }

    public void restore(MoneyTransaction transaction) {
        executor.execute(() -> {
            app.getRepository().restore(transaction.id);
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_transaction_restored));
        });
    }

    public void permanentDelete(MoneyTransaction transaction) {
        executor.execute(() -> {
            app.getRepository().permanentDelete(transaction);
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_permanently_deleted));
        });
    }

    public void saveAi(String apiUrl, String apiKey, String model) {
        executor.execute(() -> {
            app.getSettingsStore().saveAi(apiUrl, apiKey, model);
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_ai_settings_saved));
        });
    }

    public void sync() {
        SyncScheduler.enqueue(app);
    }

    public void addManualTransaction(long amount, TransactionType type, String category,
                                     String note, long occurredAt, Runnable onSaved) {
        executor.execute(() -> {
            app.getRepository().insertManual(amount, type, category, note, occurredAt);
            if (onSaved != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(onSaved);
        });
    }

    public void saveBudget(String category, long monthlyLimit) {
        executor.execute(() -> {
            app.getDatabase().budgetDao().upsert(new Budget(category.trim(), monthlyLimit));
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_budget_saved));
        });
    }

    public void removeBudget(String category) {
        executor.execute(() -> {
            app.getDatabase().budgetDao().delete(category);
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_budget_deleted));
        });
    }

    public void addCategory(String name, TransactionType type) {
        executor.execute(() -> {
            app.getRepository().insertCategory(new Category(name, type));
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_category_added));
        });
    }

    public void removeCategory(String name, TransactionType type) {
        executor.execute(() -> {
            app.getRepository().deleteCategory(name, type.name());
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_category_deleted));
        });
    }

    public void addExcludedApp(String packageName, String appName) {
        executor.execute(() -> {
            app.getDatabase().excludedAppDao().insert(new ExcludedApp(packageName, appName));
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_app_excluded, appName));
        });
    }

    public void removeExcludedApp(String packageName) {
        executor.execute(() -> {
            app.getDatabase().excludedAppDao().delete(packageName);
            status.postValue(AppLocale.localizedContext(context).getString(R.string.status_app_exclusion_removed));
        });
    }

    public List<ExcludedAppDao.SourceAppInfo> getKnownApps() {
        return app.getDatabase().excludedAppDao().getKnownApps();
    }

    public void clearStatus() {
        status.setValue(null);
    }

    @Override
    protected void onCleared() {
        executor.shutdownNow();
        super.onCleared();
    }
}
