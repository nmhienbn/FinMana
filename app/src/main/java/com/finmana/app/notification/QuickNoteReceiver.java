package com.finmana.app.notification;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import androidx.core.app.RemoteInput;

import com.finmana.app.FinManaApplication;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionRepository;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class QuickNoteReceiver extends BroadcastReceiver {
    public static final String ACTION_REPLY = "com.finmana.app.action.QUICK_NOTE_REPLY";
    public static final String ACTION_CATEGORY = "com.finmana.app.action.QUICK_NOTE_CATEGORY";
    public static final String EXTRA_CATEGORY = "category";

    private static final String TAG = "QuickNoteReceiver";
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();

    @Override
    public void onReceive(Context context, Intent intent) {
        PendingResult pendingResult = goAsync();
        EXECUTOR.execute(() -> {
            try {
                handleIntent(context, intent);
            } catch (Exception e) {
                Log.e(TAG, "Unable to save quick note details", e);
            } finally {
                pendingResult.finish();
            }
        });
    }

    private void handleIntent(Context context, Intent intent) {
        long transactionId = intent.getLongExtra(QuickNoteActivity.EXTRA_TRANSACTION_ID, -1);
        if (transactionId < 0) return;

        FinManaApplication app = (FinManaApplication) context.getApplicationContext();
        TransactionRepository repository = app.getRepository();
        MoneyTransaction transaction = repository.getById(transactionId);
        if (transaction == null) {
            QuickNoteNotifier.cancel(context, transactionId);
            return;
        }

        if (ACTION_REPLY.equals(intent.getAction())) {
            Bundle results = RemoteInput.getResultsFromIntent(intent);
            CharSequence value = results == null ? null : results.getCharSequence(QuickNoteNotifier.KEY_NOTE);
            String note = value == null ? "" : value.toString().trim();
            repository.updateNote(transactionId, note);
            if (note.isEmpty()) {
                transaction.note = note;
                QuickNoteNotifier notifier = new QuickNoteNotifier(context,
                    app.getDatabase().transactionDao(), app.getDatabase().categoryDao(),
                    app.getSettingsStore());
                notifier.refresh(transaction);
            } else {
                QuickNoteNotifier.cancel(context, transactionId);
            }
        } else if (ACTION_CATEGORY.equals(intent.getAction())) {
            String category = intent.getStringExtra(EXTRA_CATEGORY);
            if (category == null || category.trim().isEmpty()) return;
            repository.updateCategory(transactionId, category);
            if (transaction.isSplitParent()) {
                QuickNoteNotifier.cancel(context, transactionId);
                return;
            }
            if (!transaction.note.trim().isEmpty()) {
                QuickNoteNotifier.cancel(context, transactionId);
                return;
            }
            transaction.category = category.trim();
            QuickNoteNotifier notifier = new QuickNoteNotifier(context,
                app.getDatabase().transactionDao(), app.getDatabase().categoryDao(),
                app.getSettingsStore());
            notifier.refresh(transaction);
        }
    }
}
