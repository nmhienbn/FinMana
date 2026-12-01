package com.finmana.app;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.finmana.app.data.Category;
import com.finmana.app.data.DebtNames;
import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.ShareBillPlanner;
import com.finmana.app.data.SplitDraft;
import com.finmana.app.data.SplitStripState;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.TransactionType;
import com.finmana.app.notification.QuickNoteNotifier;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Person-oriented editor which persists an ordinary split with one advance part per friend. */
public class ShareBillActivity extends AppCompatActivity {
    public static final String EXTRA_TRANSACTION_ID = SplitTransactionActivity.EXTRA_TRANSACTION_ID;
    private static final String STATE_NAMES = "names";
    private static final String STATE_AMOUNTS = "amounts";
    private static final String STATE_IDS = "ids";
    private static final String STATE_ME = "me";
    private static final String STATE_MODE = "mode";
    private static final String STATE_NOTE = "note";
    private static final String STATE_CATEGORY = "category";
    private static final String STATE_DIRTY = "dirty";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<ShareBillPlanner.Participant> participants = new ArrayList<>();
    private final List<MoneyTransaction> allTransactions = new ArrayList<>();
    private final List<MoneyTransaction> oldParts = new ArrayList<>();
    private final List<PersonController> controllers = new ArrayList<>();
    private FinManaApplication app;
    private MoneyTransaction parent;
    private long parentId;
    private boolean equalMode = true;
    private boolean dirty;
    private boolean saving;
    private boolean updatingViews;
    private boolean loaded;

    private TextInputEditText editNote;
    private MaterialAutoCompleteTextView editCategory;
    private MaterialAutoCompleteTextView editPerson;
    private MaterialButtonToggleGroup modeToggle;
    private LinearLayout peopleContainer;
    private NestedScrollView scrollView;
    private View addPersonRow;
    private TextView strip;
    private TextView error;
    private LinearProgressIndicator progress;
    private MaterialButton saveButton;
    private MaterialButton toggleMe;
    private String selectedCategory;
    private final Map<String, String> categoryByLabel = new LinkedHashMap<>();
    private androidx.activity.OnBackPressedCallback backCallback;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        setTheme(ThemeHelper.getThemeResId(this));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_share_bill);
        app = (FinManaApplication) getApplication();
        parentId = getIntent().getLongExtra(EXTRA_TRANSACTION_ID, -1);
        if (parentId < 0) {
            finish();
            return;
        }
        QuickNoteNotifier.cancel(this, parentId);
        bindViews();
        if (savedInstanceState == null) load();
        else restore(savedInstanceState);
    }

    private void bindViews() {
        MaterialToolbar toolbar = findViewById(R.id.toolbarShareBill);
        toolbar.setNavigationOnClickListener(v -> confirmDiscard());
        editNote = findViewById(R.id.editShareBillNote);
        editCategory = findViewById(R.id.editShareBillCategory);
        editPerson = findViewById(R.id.editShareBillPerson);
        modeToggle = findViewById(R.id.toggleShareBillMode);
        peopleContainer = findViewById(R.id.layoutShareBillPeople);
        scrollView = findViewById(R.id.scrollShareBill);
        addPersonRow = findViewById(R.id.layoutShareBillAddPerson);
        strip = findViewById(R.id.textShareBillStrip);
        error = findViewById(R.id.textShareBillError);
        progress = findViewById(R.id.progressShareBill);
        saveButton = findViewById(R.id.buttonShareBillSave);
        toggleMe = findViewById(R.id.buttonShareBillToggleMe);
        saveButton.setEnabled(false);
        View root = findViewById(R.id.shareBillRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(view.getPaddingLeft(), bars.top, view.getPaddingRight(),
                Math.max(bars.bottom, ime.bottom));
            return windowInsets;
        });
        modeToggle.check(R.id.buttonShareBillEqual);
        modeToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked || updatingViews) return;
            boolean newEqual = checkedId == R.id.buttonShareBillEqual;
            if (newEqual == equalMode) return;
            equalMode = newEqual;
            if (equalMode) applyEqualAmounts();
            markDirty();
            renderPeople();
            updateMath();
        });
        findViewById(R.id.buttonShareBillAddPerson).setOnClickListener(v -> {
            if (addPerson()) keepPersonInputOpen();
        });
        editPerson.setOnEditorActionListener((view, actionId, event) ->
            onPersonEditorAction(actionId, event));
        editPerson.setOnItemClickListener((parentView, view, position, id) -> {
            if (addPerson()) keepPersonInputOpen();
        });
        toggleMe.setOnClickListener(v -> toggleMe());
        saveButton.setOnClickListener(v -> save());
        editNote.addTextChangedListener(new SimpleWatcher() {
            @Override public void afterTextChanged(Editable s) {
                if (!updatingViews) markDirty();
            }
        });
        editCategory.setOnItemClickListener((parentView, view, position, id) -> {
            String label = parentView.getItemAtPosition(position).toString();
            selectedCategory = categoryByLabel.getOrDefault(label, selectedCategory);
            markDirty();
        });
        backCallback = new androidx.activity.OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() { confirmDiscard(); }
        };
        getOnBackPressedDispatcher().addCallback(this, backCallback);
    }

    private void load() {
        executor.execute(() -> {
            MoneyTransaction value = app.getRepository().getById(parentId);
            if (value == null || value.type != TransactionType.EXPENSE
                    || value.internalTransfer || value.isSplitPart() || value.isPayable()) {
                runOnUiThread(this::finish);
                return;
            }
            List<MoneyTransaction> parts = app.getRepository().getParts(value.syncId);
            List<MoneyTransaction> active = app.getDatabase().transactionDao().getActiveList();
            List<MoneyTransaction> suggestions = new ArrayList<>(active);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                parent = value;
                oldParts.clear();
                oldParts.addAll(parts);
                allTransactions.clear();
                allTransactions.addAll(active);
                selectedCategory = initialCategory(parts);
                initializeParticipants(parts);
                bindParent();
                bindCategories();
                editPerson.setAdapter(new android.widget.ArrayAdapter<>(this,
                    android.R.layout.simple_dropdown_item_1line,
                    DebtNames.recentSuggestions(suggestions, 50)));
                loaded = true;
                renderPeople();
                updateMath();
            });
        });
    }

    private String initialCategory(List<MoneyTransaction> parts) {
        if (!parts.isEmpty()) return parts.get(0).category;
        return MoneyTransaction.SPLIT_CATEGORY.equals(parent.category)
            ? SplitSupport.UNCATEGORIZED : parent.category;
    }

    private void initializeParticipants(List<MoneyTransaction> parts) {
        participants.clear();
        if (parts.isEmpty()) {
            participants.add(new ShareBillPlanner.Participant(null,
                getString(R.string.share_bill_me), Math.max(0, parent.amount - parent.advancedAmount), true));
            List<String> names = DebtNames.splitPartyNames(parent.debtParty);
            for (String name : names) {
                long amount = names.size() == 1 ? parent.advancedAmount : 0;
                participants.add(new ShareBillPlanner.Participant(null, name, amount, false));
            }
            if (participants.size() == 1) equalMode = true;
            else {
                // Keep legacy advance amounts exact instead of replacing them with an equal split.
                equalMode = false;
                if (parent.advancedAmount == parent.amount) participants.get(0).amount = 0;
            }
            return;
        }
        ShareBillPlanner.Participant me = null;
        long myAmount = 0;
        for (MoneyTransaction part : parts) {
            if (part.advancedAmount > 0 && !part.debtParty.trim().isEmpty()) {
                participants.add(new ShareBillPlanner.Participant(part.syncId,
                    part.debtParty, part.advancedAmount, false));
            } else {
                if (me == null) me = new ShareBillPlanner.Participant(part.syncId,
                    getString(R.string.share_bill_me), 0, true);
                myAmount += Math.max(0, part.amount - part.advancedAmount);
            }
        }
        if (me != null) {
            me.amount = myAmount;
            participants.add(0, me);
        }
        equalMode = false;
    }

    private void bindParent() {
        updatingViews = true;
        ((TextView) findViewById(R.id.textShareBillTotal)).setText(MoneyFormat.format(parent.amount));
        String counterparty = CounterpartyExtractor.extract(parent.rawNotification);
        String date = new SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.getDefault())
            .format(new Date(parent.occurredAt));
        String meta = date;
        if (counterparty != null && !counterparty.isEmpty()) meta = counterparty + " · " + date;
        ((TextView) findViewById(R.id.textShareBillMeta)).setText(meta);
        editNote.setText(parent.note);
        updatingViews = false;
    }

    private void bindCategories() {
        categoryByLabel.clear();
        Map<String, String> canonical = new LinkedHashMap<>();
        if (selectedCategory != null) canonical.put(selectedCategory, selectedCategory);
        for (MoneyTransaction tx : allTransactions) {
            if (tx.type == TransactionType.EXPENSE && !tx.category.trim().isEmpty()
                    && !MoneyTransaction.SPLIT_CATEGORY.equals(tx.category)) {
                canonical.put(tx.category, tx.category);
            }
        }
        for (Category category : app.getRepository().getCategoriesByType(TransactionType.EXPENSE)) {
            canonical.put(category.name, category.name);
        }
        List<String> labels = new ArrayList<>();
        for (String name : canonical.keySet()) {
            String label = DisplayLabels.category(this, name);
            categoryByLabel.put(label, name);
            labels.add(label);
        }
        editCategory.setAdapter(new NonFilteringArrayAdapter<>(this,
            android.R.layout.simple_dropdown_item_1line, labels));
        updatingViews = true;
        editCategory.setText(DisplayLabels.category(this, selectedCategory), false);
        updatingViews = false;
    }

    private boolean onPersonEditorAction(int actionId, KeyEvent event) {
        boolean enterKey = event != null && event.getAction() == KeyEvent.ACTION_DOWN
            && (event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                || event.getKeyCode() == KeyEvent.KEYCODE_NUMPAD_ENTER);
        if (actionId != EditorInfo.IME_ACTION_DONE && actionId != EditorInfo.IME_ACTION_NEXT
                && !enterKey) {
            return false;
        }
        String input = editPerson.getText() == null ? "" : editPerson.getText().toString().trim();
        if (addPerson()) {
            keepPersonInputOpen();
        } else if (input.isEmpty()) {
            hidePersonKeyboard();
        }
        return true;
    }

    private void keepPersonInputOpen() {
        editPerson.requestFocus();
        editPerson.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            editPerson.requestFocus();
            InputMethodManager keyboard = (InputMethodManager)
                getSystemService(Context.INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.showSoftInput(editPerson, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private void hidePersonKeyboard() {
        InputMethodManager keyboard = (InputMethodManager)
            getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(editPerson.getWindowToken(), 0);
        editPerson.clearFocus();
    }

    private void scrollToAddPerson() {
        addPersonRow.post(() -> scrollView.smoothScrollTo(0, addPersonRow.getBottom()));
    }

    private boolean addPerson() {
        if (participants.size() >= SplitSupport.MAX_PARTS) return false;
        String name = DebtNames.displayName(editPerson.getText() == null
            ? "" : editPerson.getText().toString());
        if (name.isEmpty()) return false;
        for (ShareBillPlanner.Participant participant : participants) {
            if (DebtNames.samePerson(participant.name, name)) {
                editPerson.setText("");
                return false;
            }
        }
        participants.add(new ShareBillPlanner.Participant(null, name, 0, false));
        editPerson.setText("");
        if (equalMode) applyEqualAmounts();
        markDirty();
        renderPeople();
        updateMath();
        scrollToAddPerson();
        return true;
    }

    private void toggleMe() {
        int index = -1;
        for (int i = 0; i < participants.size(); i++) {
            if (participants.get(i).me) {
                index = i;
                break;
            }
        }
        if (index >= 0) {
            removePerson(index);
        } else {
            participants.add(0, new ShareBillPlanner.Participant(null,
                getString(R.string.share_bill_me), 0, true));
            if (equalMode) applyEqualAmounts();
            markDirty();
            renderPeople();
            updateMath();
        }
    }

    private void removePerson(int index) {
        if (index < 0 || index >= participants.size()) return;
        List<ShareBillPlanner.Participant> proposed = new ArrayList<>(participants);
        proposed.remove(index);
        if (!ShareBillPlanner.canRemoveParticipants(oldParts, allTransactions, proposed)) {
            Toast.makeText(this, R.string.share_bill_linked_removal, Toast.LENGTH_LONG).show();
            return;
        }
        participants.remove(index);
        if (equalMode && !participants.isEmpty()) applyEqualAmounts();
        markDirty();
        renderPeople();
        updateMath();
    }

    private void applyEqualAmounts() {
        if (participants.isEmpty() || parent == null) return;
        List<ShareBillPlanner.Participant> split =
            ShareBillPlanner.assignEqualAmounts(parent.amount, participants);
        participants.clear();
        participants.addAll(split);
    }

    private void renderPeople() {
        if (parent == null) return;
        updatingViews = true;
        peopleContainer.removeAllViews();
        controllers.clear();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < participants.size(); i++) {
            ShareBillPlanner.Participant participant = participants.get(i);
            View row = inflater.inflate(R.layout.item_share_bill_person, peopleContainer, false);
            PersonController controller = new PersonController(row, participant, i);
            controllers.add(controller);
            peopleContainer.addView(row);
        }
        updatingViews = false;
        toggleMe.setText(hasMe() ? R.string.share_bill_exclude_me : R.string.share_bill_include_me);
        updatingViews = true;
        modeToggle.check(equalMode ? R.id.buttonShareBillEqual : R.id.buttonShareBillCustom);
        updatingViews = false;
    }

    private boolean hasMe() {
        for (ShareBillPlanner.Participant participant : participants) if (participant.me) return true;
        return false;
    }

    private final class PersonController {
        PersonController(View root, ShareBillPlanner.Participant participant, int index) {
            Chip chip = root.findViewById(R.id.chipShareBillPerson);
            TextInputLayout amountLayout = root.findViewById(R.id.inputShareBillPersonAmount);
            TextInputEditText amount = root.findViewById(R.id.editShareBillPersonAmount);
            chip.setText(participant.me ? getString(R.string.share_bill_me) : participant.name);
            chip.setCloseIconContentDescription(getString(R.string.share_bill_remove_person,
                participant.me ? getString(R.string.share_bill_me) : participant.name));
            chip.setOnCloseIconClickListener(v -> removePerson(index));
            amount.setEnabled(!equalMode);
            amountLayout.setHelperText(equalMode
                ? getString(R.string.share_bill_amount_per_person, MoneyFormat.format(participant.amount)) : null);
            if (participant.amount > 0) amount.setText(MoneyFormat.group(participant.amount));
            AmountInputFormatter.attach(amount);
            amount.addTextChangedListener(new SimpleWatcher() {
                @Override public void afterTextChanged(Editable s) {
                    if (updatingViews || equalMode) return;
                    participant.amount = AmountInputFormatter.parse(s.toString());
                    markDirty();
                    updateMath();
                }
            });
        }
    }

    private void updateMath() {
        if (!loaded || parent == null) return;
        List<Long> amounts = new ArrayList<>();
        for (ShareBillPlanner.Participant participant : participants) amounts.add(participant.amount);
        SplitStripState state = SplitStripState.from(parent.amount, amounts);
        switch (state.kind) {
            case UNDER_ALLOCATED:
                strip.setText(getString(R.string.split_remaining_amount, MoneyFormat.format(state.remaining)));
                break;
            case OVER_ALLOCATED:
                strip.setText(getString(R.string.split_excess_amount, MoneyFormat.format(state.excess)));
                break;
            case COMPLETE:
                strip.setText(R.string.split_complete);
                break;
            default:
                strip.setText(R.string.split_check_parts);
                break;
        }
        int color = state.kind == SplitStripState.Kind.COMPLETE
            ? ContextCompat.getColor(this, R.color.income)
            : state.kind == SplitStripState.Kind.OVER_ALLOCATED
                ? ContextCompat.getColor(this, R.color.expense)
                : MaterialColors.getColor(strip, com.google.android.material.R.attr.colorPrimary);
        strip.setTextColor(color);
        progress.setIndicatorColor(color);
        long allocated = 0;
        for (ShareBillPlanner.Participant participant : participants) allocated += participant.amount;
        int percent = parent.amount <= 0 ? 0
            : (int) Math.max(0, Math.min(100, allocated * 100 / parent.amount));
        progress.setProgressCompat(percent, false);
        Set<ShareBillPlanner.ValidationError> errors =
            ShareBillPlanner.validateCustom(parent.amount, participants);
        String message = null;
        if (errors.contains(ShareBillPlanner.ValidationError.TOO_FEW_PARTICIPANTS)
                || errors.contains(ShareBillPlanner.ValidationError.FRIEND_NAME_REQUIRED)) {
            message = getString(R.string.share_bill_invalid_people);
        } else if (!errors.isEmpty()) message = getString(R.string.share_bill_invalid_amounts);
        error.setText(message);
        error.setVisibility(message == null ? View.GONE : View.VISIBLE);
        saveButton.setEnabled(errors.isEmpty() && !saving && selectedCategory != null);
    }

    private void save() {
        if (saving || parent == null) return;
        Set<ShareBillPlanner.ValidationError> errors = ShareBillPlanner.validateParticipantUpdate(
            parent.amount, oldParts, allTransactions, participants);
        if (errors.contains(ShareBillPlanner.ValidationError.LINKED_REPAYMENT_REMOVAL)) {
            Toast.makeText(this, R.string.share_bill_linked_removal, Toast.LENGTH_LONG).show();
            return;
        }
        if (!errors.isEmpty()) return;
        saving = true;
        saveButton.setEnabled(false);
        String note = editNote.getText() == null ? "" : editNote.getText().toString().trim();
        List<SplitDraft> drafts = ShareBillPlanner.buildDrafts(parent.amount, participants,
            selectedCategory, note);
        executor.execute(() -> {
            try {
                app.getRepository().saveSplit(parentId, note, drafts);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    dirty = false;
                    Toast.makeText(this, R.string.share_bill_saved, Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    saving = false;
                    updateMath();
                    Toast.makeText(this, R.string.share_bill_save_error, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void markDirty() {
        dirty = true;
        if (backCallback != null) backCallback.setEnabled(true);
    }

    private void confirmDiscard() {
        if (saving) return;
        if (!dirty) {
            finish();
            return;
        }
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.split_discard_title)
            .setMessage(R.string.split_discard_message)
            .setPositiveButton(R.string.split_discard_action, (dialog, which) -> {
                dirty = false;
                finish();
            })
            .setNegativeButton(R.string.split_continue_editing, null)
            .show();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_AMOUNTS, participants.size());
        String[] names = new String[participants.size()];
        long[] amounts = new long[participants.size()];
        String[] ids = new String[participants.size()];
        boolean[] me = new boolean[participants.size()];
        for (int i = 0; i < participants.size(); i++) {
            ShareBillPlanner.Participant p = participants.get(i);
            names[i] = p.name;
            amounts[i] = p.amount;
            ids[i] = p.syncId;
            me[i] = p.me;
        }
        outState.putStringArray(STATE_NAMES, names);
        outState.putLongArray(STATE_AMOUNTS + "_values", amounts);
        outState.putStringArray(STATE_IDS, ids);
        outState.putBooleanArray(STATE_ME, me);
        outState.putBoolean(STATE_MODE, equalMode);
        outState.putString(STATE_NOTE, editNote.getText() == null ? "" : editNote.getText().toString());
        outState.putString(STATE_CATEGORY, selectedCategory);
        outState.putBoolean(STATE_DIRTY, dirty);
    }

    private void restore(Bundle state) {
        parent = new MoneyTransaction();
        // Reload persisted metadata and keep the in-progress editor state.
        executor.execute(() -> {
            MoneyTransaction value = app.getRepository().getById(parentId);
            List<MoneyTransaction> parts = value == null ? new ArrayList<>()
                : app.getRepository().getParts(value.syncId);
            List<MoneyTransaction> active = app.getDatabase().transactionDao().getActiveList();
            runOnUiThread(() -> {
                if (value == null || isFinishing() || isDestroyed()) {
                    finish();
                    return;
                }
                parent = value;
                oldParts.clear();
                oldParts.addAll(parts);
                allTransactions.clear();
                allTransactions.addAll(active);
                participants.clear();
                String[] names = state.getStringArray(STATE_NAMES);
                long[] amounts = state.getLongArray(STATE_AMOUNTS + "_values");
                String[] ids = state.getStringArray(STATE_IDS);
                boolean[] me = state.getBooleanArray(STATE_ME);
                if (names != null && amounts != null && ids != null && me != null) {
                    for (int i = 0; i < names.length; i++) {
                        participants.add(new ShareBillPlanner.Participant(ids[i], names[i], amounts[i], me[i]));
                    }
                }
                equalMode = state.getBoolean(STATE_MODE, true);
                selectedCategory = state.getString(STATE_CATEGORY, initialCategory(parts));
                bindParent();
                updatingViews = true;
                editNote.setText(state.getString(STATE_NOTE, parent.note));
                updatingViews = false;
                bindCategories();
                loaded = true;
                renderPeople();
                dirty = state.getBoolean(STATE_DIRTY);
                backCallback.setEnabled(dirty);
                updateMath();
            });
        });
    }

    private abstract static class SimpleWatcher implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}
