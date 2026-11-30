package com.finmana.app;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.finmana.app.data.PersonRenamePlanner;
import com.finmana.app.data.TransactionRepository;
import com.finmana.app.data.v2.DebtEntity;
import com.finmana.app.data.v2.FinanceCalculatorV2;
import com.finmana.app.data.v2.ModelV2Snapshot;
import com.finmana.app.data.v2.PersonEntity;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Material 3 editor for a projected person and their bank-name aliases. */
public class PersonEditSheet extends BottomSheetDialogFragment {
    private static final String ARG_SYNC_ID = "person_sync_id";
    private static final String RESULT_PERSON_CHANGED = "person_changed";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private View root;
    private TextView avatar;
    private TextView summary;
    private TextView legacyGroupHint;
    private TextInputLayout nameLayout;
    private TextInputEditText nameInput;
    private MaterialButton saveButton;
    private LinearLayout aliasesSection;
    private ChipGroup aliasChips;
    private TextInputLayout aliasLayout;
    private TextInputEditText aliasInput;
    private MaterialButton addAliasButton;
    private MaterialButton mergeButton;

    private State state;
    private boolean busy;

    public static PersonEditSheet newInstance(String personSyncId) {
        PersonEditSheet sheet = new PersonEditSheet();
        Bundle arguments = new Bundle();
        arguments.putString(ARG_SYNC_ID, personSyncId);
        sheet.setArguments(arguments);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_person_edit, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        root = view;
        avatar = view.findViewById(R.id.textPersonAvatar);
        summary = view.findViewById(R.id.textPersonDebtSummary);
        legacyGroupHint = view.findViewById(R.id.textPersonLegacyGroupHint);
        nameLayout = view.findViewById(R.id.inputPersonName);
        nameInput = view.findViewById(R.id.editPersonName);
        saveButton = view.findViewById(R.id.buttonPersonSave);
        aliasesSection = view.findViewById(R.id.layoutPersonAliases);
        aliasChips = view.findViewById(R.id.chipsPersonAliases);
        aliasLayout = view.findViewById(R.id.inputPersonAlias);
        aliasInput = view.findViewById(R.id.editPersonAlias);
        addAliasButton = view.findViewById(R.id.buttonPersonAliasAdd);
        mergeButton = view.findViewById(R.id.buttonPersonMerge);

        saveButton.setOnClickListener(v -> saveName());
        addAliasButton.setOnClickListener(v -> addAlias());
        mergeButton.setOnClickListener(v -> showMergeTargetDialog());
        nameInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            saveName();
            return true;
        });
        aliasInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            addAlias();
            return true;
        });

        ViewCompat.setOnApplyWindowInsetsListener(view, (target, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            target.setPadding(target.getPaddingLeft(), target.getPaddingTop(),
                target.getPaddingRight(), bars.bottom);
            return windowInsets;
        });
        refreshAfterLoad();
    }

    private void refreshAfterLoad() {
        setBusy(true);
        executor.execute(() -> {
            try {
                State loaded = loadState();
                postToUi(() -> {
                    bindState(loaded);
                    setBusy(false);
                });
            } catch (RuntimeException error) {
                postError(R.string.person_load_error, false, true);
            }
        });
    }

    private State loadState() {
        TransactionRepository repository = repository();
        ModelV2Snapshot snapshot = repository.loadModelV2();
        String syncId = requireArguments().getString(ARG_SYNC_ID, "");
        PersonEntity current = null;
        List<PersonEntity> others = new ArrayList<>();
        for (PersonEntity candidate : snapshot.people) {
            if (candidate.syncId.equals(syncId)) current = candidate;
            else others.add(candidate);
        }
        if (current == null) throw new IllegalArgumentException("Unknown person");

        FinanceCalculatorV2 calculator = repository.modelV2Calculator(snapshot);
        long receivable = 0;
        long payable = 0;
        int debtCount = 0;
        for (DebtEntity debt : snapshot.debts) {
            if (debt.deleted || !syncId.equals(debt.personSyncId)) continue;
            debtCount++;
            if (DebtEntity.DIRECTION_THEY_OWE.equals(debt.direction)) {
                receivable += calculator.remaining(debt.syncId);
            } else if (DebtEntity.DIRECTION_I_OWE.equals(debt.direction)) {
                payable += calculator.remaining(debt.syncId);
            }
        }
        return new State(current, others, receivable, payable, debtCount);
    }

    private void bindState(State loaded) {
        state = loaded;
        PersonEntity person = loaded.person;
        nameInput.setText(person.displayName);
        nameInput.setSelection(nameInput.length());
        nameLayout.setError(null);
        aliasLayout.setError(null);

        avatar.setText(initials(person.displayName));
        avatar.setContentDescription(getString(R.string.person_avatar_description,
            person.displayName));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(MaterialColors.getColor(avatar,
            com.google.android.material.R.attr.colorPrimaryContainer));
        avatar.setBackground(circle);
        avatar.setTextColor(MaterialColors.getColor(avatar,
            com.google.android.material.R.attr.colorOnPrimaryContainer));

        if (loaded.receivable > 0 && loaded.payable > 0) {
            summary.setText(getString(R.string.person_debt_summary,
                MoneyFormat.format(loaded.receivable), MoneyFormat.format(loaded.payable)));
        } else if (loaded.receivable > 0) {
            summary.setText(getString(R.string.person_debt_owed_to_me,
                MoneyFormat.format(loaded.receivable)));
        } else if (loaded.payable > 0) {
            summary.setText(getString(R.string.person_debt_i_owe,
                MoneyFormat.format(loaded.payable)));
        } else {
            summary.setText(R.string.person_debt_settled);
        }
        legacyGroupHint.setVisibility(person.legacyGroup ? View.VISIBLE : View.GONE);
        aliasesSection.setVisibility(person.legacyGroup ? View.GONE : View.VISIBLE);
        mergeButton.setVisibility(person.legacyGroup ? View.GONE : View.VISIBLE);
        renderAliases();
    }

    private void saveName() {
        if (busy || state == null) return;
        String name = typed(nameInput);
        if (name.isEmpty()) {
            nameLayout.setError(getString(R.string.person_name_required));
            return;
        }
        nameLayout.setError(null);
        runChange(Change.NAME, repository -> repository.renamePerson(state.person.syncId, name));
    }

    private void addAlias() {
        if (busy || state == null || state.person.legacyGroup) return;
        String alias = typed(aliasInput);
        List<String> aliases = PersonRenamePlanner.parseAliases(state.person.aliases);
        if (alias.isEmpty() || PersonRenamePlanner.sameName(alias, state.person.displayName)
                || PersonRenamePlanner.containsName(aliases, alias)) {
            aliasLayout.setError(getString(R.string.person_alias_invalid));
            return;
        }
        aliases.add(alias);
        aliasLayout.setError(null);
        runChange(Change.ALIASES,
            repository -> repository.updatePersonAliases(state.person.syncId, aliases));
    }

    private void removeAlias(String alias) {
        if (busy || state == null || state.person.legacyGroup) return;
        List<String> aliases = PersonRenamePlanner.parseAliases(state.person.aliases);
        aliases.remove(alias);
        runChange(Change.ALIASES,
            repository -> repository.updatePersonAliases(state.person.syncId, aliases));
    }

    private void showMergeTargetDialog() {
        if (busy || state == null || state.person.legacyGroup) return;
        if (state.others.isEmpty()) {
            Snackbar.make(root, R.string.person_merge_target_required, Snackbar.LENGTH_SHORT).show();
            return;
        }

        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        int horizontal = Math.round(24 * getResources().getDisplayMetrics().density);
        int vertical = Math.round(8 * getResources().getDisplayMetrics().density);
        content.setPadding(horizontal, vertical, horizontal, vertical);
        TextInputLayout targetLayout = new TextInputLayout(requireContext());
        targetLayout.setHint(getString(R.string.person_merge_target_hint));
        targetLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        targetLayout.setEndIconMode(TextInputLayout.END_ICON_DROPDOWN_MENU);
        MaterialAutoCompleteTextView targetInput =
            new MaterialAutoCompleteTextView(requireContext());
        targetInput.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        targetInput.setInputType(android.text.InputType.TYPE_NULL);
        List<String> names = new ArrayList<>();
        for (PersonEntity candidate : state.others) names.add(candidate.displayName);
        targetInput.setAdapter(new NonFilteringArrayAdapter<>(requireContext(),
            android.R.layout.simple_dropdown_item_1line, names));
        targetLayout.addView(targetInput);
        content.addView(targetLayout, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final PersonEntity[] selected = {null};
        targetInput.setOnItemClickListener((parent, view, position, id) -> {
            selected[0] = state.others.get(position);
            targetLayout.setError(null);
        });
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.person_merge_title)
            .setView(content)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_continue, null)
            .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(v -> {
                if (selected[0] == null) {
                    targetLayout.setError(getString(R.string.person_merge_target_required));
                    return;
                }
                dialog.dismiss();
                confirmMerge(selected[0]);
            }));
        dialog.show();
    }

    private void confirmMerge(PersonEntity target) {
        new MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.person_merge_confirmation_title)
            .setMessage(getResources().getQuantityString(
                R.plurals.person_merge_confirmation_message, state.debtCount,
                state.debtCount, state.person.displayName, target.displayName))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.person_merge_confirm_action,
                (dialog, which) -> runChange(Change.MERGE,
                    repository -> repository.mergePeople(state.person.syncId, target.syncId)))
            .show();
    }

    private void runChange(Change change, RepositoryChange operation) {
        if (busy) return;
        setBusy(true);
        executor.execute(() -> {
            try {
                TransactionRepository repository = repository();
                operation.run(repository);
                if (change == Change.MERGE) {
                    postToUi(() -> {
                        notifyChanged();
                        Toast.makeText(requireContext(), R.string.person_merged,
                            Toast.LENGTH_SHORT).show();
                        dismiss();
                    });
                    return;
                }
                State loaded = loadState();
                postToUi(() -> {
                    bindState(loaded);
                    setBusy(false);
                    notifyChanged();
                    Toast.makeText(requireContext(), change == Change.NAME
                        ? R.string.person_name_saved : R.string.person_aliases_saved,
                        Toast.LENGTH_SHORT).show();
                });
            } catch (IllegalArgumentException error) {
                postError(change == Change.NAME ? R.string.person_name_duplicate
                    : R.string.person_save_error, change == Change.NAME, false);
            } catch (RuntimeException error) {
                postError(R.string.person_save_error, false, false);
            }
        });
    }

    private void renderAliases() {
        aliasChips.removeAllViews();
        if (state == null) return;
        for (String alias : PersonRenamePlanner.parseAliases(state.person.aliases)) {
            Chip chip = new Chip(requireContext());
            chip.setText(alias);
            chip.setCloseIconVisible(true);
            chip.setEnabled(!busy);
            chip.setOnCloseIconClickListener(v -> removeAlias(alias));
            aliasChips.addView(chip);
        }
        aliasInput.setText("");
    }

    private void setBusy(boolean value) {
        busy = value;
        nameInput.setEnabled(!value);
        saveButton.setEnabled(!value);
        aliasInput.setEnabled(!value);
        addAliasButton.setEnabled(!value);
        mergeButton.setEnabled(!value);
        for (int i = 0; i < aliasChips.getChildCount(); i++) {
            aliasChips.getChildAt(i).setEnabled(!value);
        }
    }

    private void notifyChanged() {
        getParentFragmentManager().setFragmentResult(RESULT_PERSON_CHANGED, Bundle.EMPTY);
    }

    private TransactionRepository repository() {
        return ((FinManaApplication) requireActivity().getApplication()).getRepository();
    }

    private void postError(int message, boolean nameField, boolean close) {
        postToUi(() -> {
            setBusy(false);
            if (nameField) nameLayout.setError(getString(message));
            else Snackbar.make(root, message, Snackbar.LENGTH_SHORT).show();
            if (close) dismiss();
        });
    }

    private void postToUi(Runnable action) {
        Activity activity = getActivity();
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (isAdded()) action.run();
        });
    }

    private static String typed(TextInputEditText input) {
        return input.getText() == null ? "" : PersonRenamePlanner.cleanName(
            input.getText().toString());
    }

    private static String initials(String name) {
        StringBuilder result = new StringBuilder();
        for (String word : PersonRenamePlanner.cleanName(name).split(" ")) {
            for (int offset = 0; offset < word.length();) {
                int codePoint = word.codePointAt(offset);
                if (Character.isLetterOrDigit(codePoint)) {
                    result.appendCodePoint(Character.toUpperCase(codePoint));
                    break;
                }
                offset += Character.charCount(codePoint);
            }
            if (result.length() == 2) break;
        }
        return result.length() == 0 ? "?" : result.toString();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!(getDialog() instanceof BottomSheetDialog)) return;
        BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private enum Change { NAME, ALIASES, MERGE }

    private interface RepositoryChange {
        void run(TransactionRepository repository);
    }

    private static final class State {
        final PersonEntity person;
        final List<PersonEntity> others;
        final long receivable;
        final long payable;
        final int debtCount;

        State(PersonEntity person, List<PersonEntity> others, long receivable, long payable,
              int debtCount) {
            this.person = person;
            this.others = others;
            this.receivable = receivable;
            this.payable = payable;
            this.debtCount = debtCount;
        }
    }
}
