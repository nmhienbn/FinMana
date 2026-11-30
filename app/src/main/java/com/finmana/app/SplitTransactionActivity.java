package com.finmana.app;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.finmana.app.data.Category;
import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.SplitDraft;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.SplitStripState;
import com.finmana.app.data.TransactionType;
import com.finmana.app.notification.QuickNoteNotifier;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Editor for allocating one bank transaction to several ordinary child transactions. */
public class SplitTransactionActivity extends AppCompatActivity {
    public static final String EXTRA_TRANSACTION_ID = QuickNoteNotifierExtra.ID;
    public static final String EXTRA_PART_SYNC_ID = "part_sync_id";
    public static final String EXTRA_LINKS_CONFIRMED = "split_links_confirmed";
    private static final String STATE_PARENT = "parent";
    private static final String STATE_DRAFTS = "drafts";
    private static final String STATE_PARENT_NOTE = "parent_note";
    private static final String STATE_ALL_TRANSACTIONS = "all_transactions";
    private static final String STATE_CATEGORY_NAMES = "category_names";
    private static final String STATE_ALREADY_SPLIT = "already_split";
    private static final String STATE_DIRTY = "dirty";

    // Context-free alias avoids coupling callers to the notification presentation class.
    private static final class QuickNoteNotifierExtra {
        static final String ID = com.finmana.app.notification.QuickNoteActivity.EXTRA_TRANSACTION_ID;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<SplitDraft> drafts = new ArrayList<>();
    private final List<PartController> controllers = new ArrayList<>();
    private final List<MoneyTransaction> allTransactions = new ArrayList<>();
    private final Set<String> categoryNames = new LinkedHashSet<>();
    private FinManaApplication app;
    private MoneyTransaction parent;
    private long parentId;
    private boolean alreadySplit;
    private boolean dirty;
    private boolean saving;
    private boolean updatingViews;
    private String focusedPartId;

    private MaterialToolbar toolbar;
    private LinearLayout partsContainer;
    private TextInputEditText parentNote;
    private LinearProgressIndicator progress;
    private TextView remainingText;
    private TextView errorText;
    private MaterialButton saveButton;
    private MaterialButton addButton;
    private androidx.activity.OnBackPressedCallback discardBackCallback;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        setTheme(ThemeHelper.getThemeResId(this));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_split_transaction);
        app = (FinManaApplication) getApplication();
        parentId = getIntent().getLongExtra(EXTRA_TRANSACTION_ID, -1);
        focusedPartId = getIntent().getStringExtra(EXTRA_PART_SYNC_ID);
        if (parentId < 0) {
            finish();
            return;
        }
        QuickNoteNotifier.cancel(this, parentId);
        bindViews();
        if (savedInstanceState == null) load();
        else restoreEditor(savedInstanceState);
    }

    private void bindViews() {
        toolbar = findViewById(R.id.toolbarSplit);
        partsContainer = findViewById(R.id.layoutSplitParts);
        parentNote = findViewById(R.id.editSplitParentNote);
        progress = findViewById(R.id.progressSplit);
        remainingText = findViewById(R.id.textSplitRemaining);
        errorText = findViewById(R.id.textSplitError);
        saveButton = findViewById(R.id.buttonSplitSave);
        addButton = findViewById(R.id.buttonSplitAddPart);
        View root = findViewById(R.id.splitRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(view.getPaddingLeft(), bars.top, view.getPaddingRight(),
                Math.max(bars.bottom, ime.bottom));
            return windowInsets;
        });
        saveButton.setEnabled(false);
        addButton.setEnabled(false);
        toolbar.setNavigationOnClickListener(v -> confirmDiscard());
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.split_menu_divide_evenly) {
                divideEvenly();
                return true;
            }
            if (item.getItemId() == R.id.split_menu_unsplit) {
                confirmUnsplit();
                return true;
            }
            return false;
        });
        addButton.setOnClickListener(v -> addPart());
        saveButton.setOnClickListener(v -> save());
        findViewById(R.id.buttonSplitRaw).setOnClickListener(v -> {
            TextView raw = findViewById(R.id.textSplitRaw);
            boolean showing = raw.getVisibility() == View.VISIBLE;
            raw.setVisibility(showing ? View.GONE : View.VISIBLE);
            ((MaterialButton) v).setText(showing ? R.string.show_raw_notification
                : R.string.hide_raw_notification);
        });
        parentNote.addTextChangedListener(new SimpleWatcher() {
            @Override public void afterTextChanged(Editable s) {
                if (!updatingViews) markDirty();
            }
        });
        discardBackCallback = new androidx.activity.OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() { confirmDiscard(); }
        };
        getOnBackPressedDispatcher().addCallback(this, discardBackCallback);
    }

    private void load() {
        executor.execute(() -> {
            MoneyTransaction loaded = app.getRepository().getById(parentId);
            if (loaded == null || loaded.internalTransfer || loaded.isSplitPart()) {
                runOnUiThread(this::finish);
                return;
            }
            List<MoneyTransaction> oldParts = app.getRepository().getParts(loaded.syncId);
            List<MoneyTransaction> active = app.getDatabase().transactionDao().getActiveList();
            Set<String> names = new LinkedHashSet<>();
            for (MoneyTransaction tx : active) {
                if (tx.type == loaded.type && !tx.category.trim().isEmpty()
                        && !MoneyTransaction.SPLIT_CATEGORY.equals(tx.category)) names.add(tx.category);
            }
            for (Category category : app.getRepository().getCategoriesByType(loaded.type)) {
                if (!MoneyTransaction.SPLIT_CATEGORY.equals(category.name)) names.add(category.name);
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                parent = loaded;
                alreadySplit = loaded.isSplitParent();
                allTransactions.clear();
                allTransactions.addAll(active);
                categoryNames.clear();
                categoryNames.addAll(names);
                initializeDrafts(oldParts);
                bindParent();
                renderParts();
                toolbar.getMenu().findItem(R.id.split_menu_unsplit).setVisible(alreadySplit);
                addButton.setEnabled(true);
                updateEditorMath();
                if (!alreadySplit && !getIntent().getBooleanExtra(EXTRA_LINKS_CONFIRMED, false)
                        && parentHasRepaymentLinks()) {
                    confirmLinkedSplit();
                }
            });
        });
    }

    private void initializeDrafts(List<MoneyTransaction> oldParts) {
        drafts.clear();
        if (!oldParts.isEmpty()) {
            for (int i = 0; i < oldParts.size(); i++) {
                MoneyTransaction part = oldParts.get(i);
                    SplitDraft draft = new SplitDraft(part.syncId, part.amount, part.category, part.note,
                    part.isAdvance(), part.debtParty, part.reimbursementForSyncId,
                    i == oldParts.size() - 1);
                draft.advancedAmount = part.advancedAmount;
                drafts.add(draft);
            }
        } else {
            String firstCategory = MoneyTransaction.SPLIT_CATEGORY.equals(parent.category)
                ? SplitSupport.UNCATEGORIZED : parent.category;
            SplitDraft first = new SplitDraft(null, 0, firstCategory, parent.note,
                false, "", "", false);
            if (parent.type == TransactionType.EXPENSE && parent.advancedAmount > 0) {
                first.advance = true;
                first.advancedAmount = parent.advancedAmount;
                first.debtParty = parent.debtParty;
            } else if (parent.type == TransactionType.INCOME
                    && !parent.reimbursementForSyncId.isEmpty()) {
                first.reimbursementFor = parent.reimbursementForSyncId;
            }
            drafts.add(first);
            drafts.add(new SplitDraft(null, parent.amount, SplitSupport.UNCATEGORIZED, "",
                false, "", "", true));
        }
    }

    private void bindParent() {
        updatingViews = true;
        boolean income = parent.type == TransactionType.INCOME;
        TextView total = findViewById(R.id.textSplitTotal);
        total.setText(MoneyFormat.format(parent.amount));
        total.setTextColor(ContextCompat.getColor(this,
            income ? R.color.income : R.color.expense));
        String type = getString(income ? R.string.transaction_income : R.string.transaction_expense);
        String time = new SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.getDefault())
            .format(new Date(parent.occurredAt));
        ((TextView) findViewById(R.id.textSplitMeta)).setText(
            getString(R.string.transaction_details_inline, type,
                DisplayLabels.sourceName(this, parent.sourceName), time));
        parentNote.setText(parent.note);
        TextView raw = findViewById(R.id.textSplitRaw);
        raw.setText(parent.rawNotification);
        findViewById(R.id.buttonSplitRaw).setVisibility(
            parent.rawNotification.isEmpty() ? View.GONE : View.VISIBLE);
        updatingViews = false;
    }

    private void renderParts() {
        updatingViews = true;
        partsContainer.removeAllViews();
        controllers.clear();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < drafts.size(); i++) {
            SplitDraft draft = drafts.get(i);
            View view = inflater.inflate(R.layout.item_split_part, partsContainer, false);
            PartController controller = new PartController(view, draft, i);
            controllers.add(controller);
            partsContainer.addView(view);
            if (focusedPartId != null && focusedPartId.equals(draft.syncId)) {
                controller.amount.requestFocus();
                focusedPartId = null;
            }
        }
        updatingViews = false;
        refreshPartTitles();
    }

    private void refreshPartTitles() {
        for (int i = 0; i < controllers.size(); i++) {
            PartController controller = controllers.get(i);
            controller.title.setText(getString(R.string.split_part_title, i + 1));
            controller.remove.setVisibility(drafts.size() > 2 ? View.VISIBLE : View.GONE);
            controller.amountLayout.setHelperTextEnabled(false);
        }
        addButton.setEnabled(parent != null && drafts.size() < SplitSupport.MAX_PARTS);
    }

    private final class PartController {
        final SplitDraft draft;
        final TextView title;
        final ImageButton remove;
        final TextInputLayout amountLayout;
        final TextInputEditText amount;
        final TextInputEditText note;
        final TextInputEditText debtParty;
        final TextInputLayout debtPartyLayout;
        final TextInputLayout reimbursementLayout;
        final MaterialAutoCompleteTextView reimbursement;
        final ChipGroup categoryGroup;
        final Chip purpose;
        Map<String, String> debtOptions = new java.util.LinkedHashMap<>();

        PartController(View root, SplitDraft draft, int index) {
            this.draft = draft;
            title = root.findViewById(R.id.textSplitPartTitle);
            remove = root.findViewById(R.id.buttonSplitRemovePart);
            amountLayout = root.findViewById(R.id.inputSplitPartAmount);
            amount = root.findViewById(R.id.editSplitPartAmount);
            note = root.findViewById(R.id.editSplitPartNote);
            debtParty = root.findViewById(R.id.editSplitPartDebtParty);
            debtPartyLayout = root.findViewById(R.id.inputSplitPartDebtParty);
            reimbursementLayout = root.findViewById(R.id.inputSplitPartReimbursement);
            reimbursement = root.findViewById(R.id.editSplitPartReimbursement);
            categoryGroup = root.findViewById(R.id.chipGroupSplitPartCategories);
            purpose = root.findViewById(R.id.chipSplitPartPurpose);

            AmountInputFormatter.attach(amount);
            if (draft.amount != 0) amount.setText(MoneyFormat.group(draft.amount));
            note.setText(draft.note);
            debtParty.setText(draft.debtParty);
            boolean income = parent.type == TransactionType.INCOME;
            purpose.setText(DisplayLabels.purpose(SplitTransactionActivity.this, income
                ? DisplayLabels.PURPOSE_REIMBURSEMENT : DisplayLabels.PURPOSE_ADVANCE));
            purpose.setChecked(income ? !draft.reimbursementFor.isEmpty() : draft.advance);
            updatePurposeVisibility();
            debtOptions = DebtOptionsHelper.bind(SplitTransactionActivity.this, reimbursement,
                allTransactions, draft.reimbursementFor);
            renderCategoryChips();

            amount.addTextChangedListener(new SimpleWatcher() {
                @Override public void afterTextChanged(Editable s) {
                    if (updatingViews) return;
                    draft.amount = AmountInputFormatter.parse(s.toString());
                    if (draft.auto && controllers.indexOf(PartController.this) == drafts.size() - 1) {
                        draft.auto = false;
                    }
                    onAmountEdited(PartController.this);
                }
            });
            note.addTextChangedListener(new SimpleWatcher() {
                @Override public void afterTextChanged(Editable s) {
                    if (updatingViews) return;
                    draft.note = s.toString();
                    markDirty();
                }
            });
            debtParty.addTextChangedListener(new SimpleWatcher() {
                @Override public void afterTextChanged(Editable s) {
                    if (updatingViews) return;
                    draft.debtParty = s.toString();
                    markDirty();
                }
            });
            purpose.setOnCheckedChangeListener((button, checked) -> {
                if (updatingViews) return;
                if (parent.type == TransactionType.EXPENSE) {
                    draft.advance = checked;
                    if (checked && draft.advancedAmount <= 0) draft.advancedAmount = draft.amount;
                    if (!checked) {
                        draft.debtParty = "";
                        draft.advancedAmount = 0;
                    }
                } else if (!checked) {
                    draft.reimbursementFor = "";
                    reimbursement.setText("", false);
                }
                updatePurposeVisibility();
                markDirty();
            });
            reimbursement.setOnItemClickListener((parentView, selected, position, id) -> {
                String label = parentView.getItemAtPosition(position).toString();
                draft.reimbursementFor = debtOptions.getOrDefault(label, "");
                purpose.setChecked(!draft.reimbursementFor.isEmpty());
                markDirty();
            });
            amountLayout.setEndIconOnClickListener(v -> takeRemaining(this));
            remove.setOnClickListener(v -> confirmRemovePart(this));
        }

        void updatePurposeVisibility() {
            boolean income = parent.type == TransactionType.INCOME;
            debtPartyLayout.setVisibility(!income && purpose.isChecked() ? View.VISIBLE : View.GONE);
            reimbursementLayout.setVisibility(income && purpose.isChecked() ? View.VISIBLE : View.GONE);
        }

        void renderCategoryChips() {
            categoryGroup.removeAllViews();
            Set<String> names = new LinkedHashSet<>(categoryNames);
            if (!draft.category.trim().isEmpty()
                    && !MoneyTransaction.SPLIT_CATEGORY.equals(draft.category)) names.add(draft.category);
            int selected = View.NO_ID;
            for (String name : names) {
                Chip chip = new Chip(SplitTransactionActivity.this);
                chip.setId(View.generateViewId());
                chip.setTag(name);
                chip.setText(DisplayLabels.category(SplitTransactionActivity.this, name));
                chip.setCheckable(true);
                chip.setOnClickListener(v -> {
                    draft.category = name;
                    markDirty();
                });
                categoryGroup.addView(chip);
                if (name.equals(draft.category)) selected = chip.getId();
            }
            if (selected != View.NO_ID) categoryGroup.check(selected);
            Chip other = new Chip(SplitTransactionActivity.this);
            other.setText(R.string.split_other_category);
            other.setCheckable(false);
            other.setOnClickListener(v -> showAddCategory(this));
            categoryGroup.addView(other);
        }
    }

    private void showAddCategory(PartController controller) {
        TextInputEditText input = new TextInputEditText(this);
        input.setHint(R.string.category_name);
        int padding = Math.round(20 * getResources().getDisplayMetrics().density);
        input.setPadding(padding, padding, padding, padding);
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.add_category)
            .setView(input)
            .setPositiveButton(R.string.action_add, (dialog, which) -> {
                String name = input.getText() == null ? "" : input.getText().toString().trim();
                if (name.isEmpty() || MoneyTransaction.SPLIT_CATEGORY.equals(name)) return;
                executor.execute(() -> app.getRepository().insertCategory(
                    new Category(name, parent.type)));
                categoryNames.add(name);
                controller.draft.category = name;
                controller.renderCategoryChips();
                markDirty();
            })
            .setNegativeButton(R.string.action_cancel, null)
            .show();
    }

    private void markDirty() {
        dirty = true;
        if (discardBackCallback != null) discardBackCallback.setEnabled(true);
    }

    private void onAmountEdited(PartController edited) {
        markDirty();
        updateAutoLast(edited);
        updateEditorMath();
        refreshPartTitles();
    }

    private void updateAutoLast(PartController edited) {
        if (drafts.isEmpty() || !drafts.get(drafts.size() - 1).auto) return;
        int lastIndex = drafts.size() - 1;
        long allocated = 0;
        for (int i = 0; i < lastIndex; i++) allocated += drafts.get(i).amount;
        long value = parent.amount - allocated;
        SplitDraft last = drafts.get(lastIndex);
        last.amount = value;
        PartController controller = controllers.get(lastIndex);
        updatingViews = true;
        controller.amount.setText(value > 0 ? MoneyFormat.group(value) : "");
        updatingViews = false;
    }

    private void takeRemaining(PartController target) {
        long allocated = 0;
        for (SplitDraft draft : drafts) if (draft != target.draft) allocated += draft.amount;
        long remaining = parent.amount - allocated;
        updatingViews = true;
        target.draft.amount = Math.max(0, remaining);
        target.draft.auto = false;
        target.amount.setText(remaining > 0 ? MoneyFormat.group(remaining) : "");
        updatingViews = false;
        markDirty();
        updateAutoLast(target);
        updateEditorMath();
        refreshPartTitles();
    }

    private void addPart() {
        if (drafts.size() >= SplitSupport.MAX_PARTS) return;
        if (!drafts.isEmpty()) drafts.get(drafts.size() - 1).auto = false;
        long remaining = SplitSupport.remaining(parent.amount, amounts());
        SplitDraft added = new SplitDraft(null, Math.max(0, remaining), "Chưa phân loại", "",
            false, "", "", true);
        drafts.add(added);
        markDirty();
        renderParts();
        updateEditorMath();
        controllers.get(controllers.size() - 1).amount.requestFocus();
    }

    private void confirmRemovePart(PartController controller) {
        Runnable remove = () -> {
            int index = drafts.indexOf(controller.draft);
            if (index < 0 || drafts.size() <= 2) return;
            boolean removedLast = index == drafts.size() - 1;
            drafts.remove(index);
            if (removedLast && !drafts.isEmpty()) drafts.get(drafts.size() - 1).auto = true;
            markDirty();
            renderParts();
            updateAutoLast(null);
            updateEditorMath();
        };
        if (hasLinkedRepayments(controller.draft)) {
            new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.split_remove_linked_part_title)
                .setMessage(R.string.split_remove_linked_part_message)
                .setPositiveButton(R.string.split_remove_part_action, (d, w) -> remove.run())
                .setNegativeButton(R.string.action_cancel, null)
                .show();
        } else remove.run();
    }

    private boolean hasLinkedRepayments(SplitDraft draft) {
        if (draft.syncId == null) return false;
        for (MoneyTransaction tx : allTransactions) {
            if (draft.syncId.equals(tx.reimbursementForSyncId)) return true;
        }
        return false;
    }

    private void divideEvenly() {
        if (parent == null) return;
        List<Long> values = SplitSupport.splitEvenly(parent.amount, drafts.size());
        updatingViews = true;
        for (int i = 0; i < drafts.size(); i++) {
            drafts.get(i).amount = values.get(i);
            drafts.get(i).auto = i == drafts.size() - 1;
            controllers.get(i).amount.setText(MoneyFormat.group(values.get(i)));
        }
        updatingViews = false;
        markDirty();
        updateEditorMath();
        refreshPartTitles();
    }

    private List<Long> amounts() {
        List<Long> result = new ArrayList<>();
        for (SplitDraft draft : drafts) result.add(draft.amount);
        return result;
    }

    private void updateEditorMath() {
        if (parent == null) return;
        List<Long> amounts = amounts();
        long remaining = SplitSupport.remaining(parent.amount, amounts);
        for (Long amount : amounts) {
            if (amount != null && amount < 0) {
                remaining = amount;
                break;
            }
        }
        SplitStripState strip = SplitStripState.from(parent.amount, amounts);
        int color;
        if (strip.kind == SplitStripState.Kind.COMPLETE) {
            color = ContextCompat.getColor(this, R.color.income);
        } else if (strip.kind == SplitStripState.Kind.OVER_ALLOCATED) {
            color = ContextCompat.getColor(this, R.color.expense);
        } else if (strip.kind == SplitStripState.Kind.MISSING_AMOUNT) {
            color = ContextCompat.getColor(this, R.color.warning);
        } else {
            color = MaterialColors.getColor(remainingText,
                com.google.android.material.R.attr.colorPrimary);
        }
        remainingText.setText(formatStripMessage(strip));
        remainingText.setTextColor(color);
        progress.setIndicatorColor(color);
        long allocated = parent.amount - Math.max(0, remaining);
        int percent = parent.amount <= 0 ? 0
            : (int) Math.max(0, Math.min(100, allocated * 100 / parent.amount));
        progress.setProgressCompat(percent, false);

        SplitSupport.ValidationError error = SplitSupport.validate(parent.amount, amounts);
        saveButton.setEnabled(error == null && !saving);
        String message = null;
        if (error == SplitSupport.ValidationError.ZERO_AMOUNT) {
            message = getString(R.string.split_amount_positive_required);
        } else if (error == SplitSupport.ValidationError.OVER_ALLOCATED) {
            message = getString(R.string.split_excess_amount, MoneyFormat.format(Math.abs(remaining)));
        } else if (error == SplitSupport.ValidationError.UNDER_ALLOCATED) {
            message = getString(R.string.split_total_required, MoneyFormat.format(parent.amount));
        } else if (error == SplitSupport.ValidationError.TOO_MANY) {
            message = getString(R.string.split_too_many_parts, SplitSupport.MAX_PARTS);
        }
        errorText.setText(message);
        errorText.setVisibility(message == null ? View.GONE : View.VISIBLE);
    }

    private String formatStripMessage(SplitStripState strip) {
        switch (strip.kind) {
            case MISSING_AMOUNT:
                return strip.missingPartPosition > 0
                    ? getString(R.string.split_missing_part_amount, strip.missingPartPosition)
                    : getString(R.string.split_check_parts);
            case UNDER_ALLOCATED:
                return getString(R.string.split_remaining_amount, MoneyFormat.format(strip.remaining));
            case OVER_ALLOCATED:
                return getString(R.string.split_excess_amount, MoneyFormat.format(strip.excess));
            case COMPLETE:
            default:
                return getString(R.string.split_complete);
        }
    }

    private void save() {
        if (parent == null || saving || SplitSupport.validate(parent.amount, amounts()) != null) return;
        saving = true;
        saveButton.setEnabled(false);
        addButton.setEnabled(false);
        String note = parentNote.getText() == null ? "" : parentNote.getText().toString();
        List<SplitDraft> copy = new ArrayList<>();
        for (SplitDraft draft : drafts) {
            SplitDraft copied = new SplitDraft(draft.syncId, draft.amount, draft.category, draft.note,
                draft.advance, draft.debtParty, draft.reimbursementFor, draft.auto);
            copied.advancedAmount = draft.advancedAmount;
            copy.add(copied);
        }
        executor.execute(() -> {
            try {
                app.getRepository().saveSplit(parentId, note, copy);
                runOnUiThread(() -> {
                    dirty = false;
                    Toast.makeText(this, R.string.split_saved, Toast.LENGTH_SHORT).show();
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    saving = false;
                    addButton.setEnabled(true);
                    updateEditorMath();
                    Toast.makeText(this, R.string.split_save_error, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private boolean parentHasRepaymentLinks() {
        if (parent.advancedAmount > 0 || !parent.reimbursementForSyncId.isEmpty()) return true;
        for (MoneyTransaction tx : allTransactions) {
            if (parent.syncId.equals(tx.reimbursementForSyncId)) return true;
        }
        return false;
    }

    private void confirmLinkedSplit() {
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.split_linked_debt_title)
            .setMessage(R.string.split_linked_debt_message)
            .setPositiveButton(R.string.action_continue, null)
            .setNegativeButton(R.string.action_cancel, (dialog, which) -> {
                dirty = false;
                finish();
            })
            .show();
    }

    private void confirmUnsplit() {
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.unsplit_title)
            .setMessage(R.string.unsplit_message)
            .setPositiveButton(R.string.unsplit_action, (dialog, which) -> {
                if (saving) return;
                saving = true;
                executor.execute(() -> {
                    app.getRepository().unsplit(parentId);
                    runOnUiThread(() -> {
                        dirty = false;
                        Toast.makeText(this, R.string.unsplit_saved, Toast.LENGTH_SHORT).show();
                        finish();
                    });
                });
            })
            .setNegativeButton(R.string.action_cancel, null)
            .show();
    }

    @Override
    public boolean onKeyUp(int keyCode, android.view.KeyEvent event) {
        if (keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        }
        return super.onKeyUp(keyCode, event);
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

    private void restoreEditor(Bundle state) {
        parent = (MoneyTransaction) state.getSerializable(STATE_PARENT);
        if (parent == null) {
            load();
            return;
        }
        alreadySplit = state.getBoolean(STATE_ALREADY_SPLIT);
        drafts.clear();
        java.io.Serializable savedDrafts = state.getSerializable(STATE_DRAFTS);
        if (savedDrafts instanceof ArrayList) {
            for (Object value : (ArrayList<?>) savedDrafts) {
                if (value instanceof SplitDraft) drafts.add((SplitDraft) value);
            }
        }
        allTransactions.clear();
        java.io.Serializable savedTransactions = state.getSerializable(STATE_ALL_TRANSACTIONS);
        if (savedTransactions instanceof ArrayList) {
            for (Object value : (ArrayList<?>) savedTransactions) {
                if (value instanceof MoneyTransaction) allTransactions.add((MoneyTransaction) value);
            }
        }
        categoryNames.clear();
        String[] names = state.getStringArray(STATE_CATEGORY_NAMES);
        if (names != null) categoryNames.addAll(java.util.Arrays.asList(names));
        bindParent();
        updatingViews = true;
        parentNote.setText(state.getString(STATE_PARENT_NOTE, parent.note));
        updatingViews = false;
        renderParts();
        toolbar.getMenu().findItem(R.id.split_menu_unsplit).setVisible(alreadySplit);
        addButton.setEnabled(true);
        dirty = state.getBoolean(STATE_DIRTY);
        discardBackCallback.setEnabled(dirty);
        updateEditorMath();
    }

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        if (parent != null) {
            outState.putSerializable(STATE_PARENT, parent);
            ArrayList<SplitDraft> draftCopy = new ArrayList<>();
            for (SplitDraft draft : drafts) {
                SplitDraft copied = new SplitDraft(draft.syncId, draft.amount, draft.category,
                    draft.note, draft.advance, draft.debtParty, draft.reimbursementFor, draft.auto);
                copied.advancedAmount = draft.advancedAmount;
                draftCopy.add(copied);
            }
            outState.putSerializable(STATE_DRAFTS, draftCopy);
            outState.putString(STATE_PARENT_NOTE, parentNote.getText() == null
                ? parent.note : parentNote.getText().toString());
            outState.putSerializable(STATE_ALL_TRANSACTIONS, new ArrayList<>(allTransactions));
            outState.putStringArray(STATE_CATEGORY_NAMES, categoryNames.toArray(new String[0]));
            outState.putBoolean(STATE_ALREADY_SPLIT, alreadySplit);
            outState.putBoolean(STATE_DIRTY, dirty);
        }
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private abstract static class SimpleWatcher implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
    }
}
