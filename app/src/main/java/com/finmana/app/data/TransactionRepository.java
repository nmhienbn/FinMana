package com.finmana.app.data;

import android.content.Context;

import androidx.lifecycle.LiveData;

import com.finmana.app.AppLocale;
import com.finmana.app.BuildConfig;
import com.finmana.app.R;
import com.finmana.app.data.v2.DebtEntity;
import com.finmana.app.data.v2.DebtPaymentEntity;
import com.finmana.app.data.v2.FinanceCalculatorV2;
import com.finmana.app.data.v2.LegacyProjector;
import com.finmana.app.data.v2.ModelV2Dao;
import com.finmana.app.data.v2.ModelV2Snapshot;
import com.finmana.app.data.v2.PersonEntity;
import com.finmana.app.google.GoogleSheetsSync;
import com.finmana.app.google.SplitMergeDecision;
import com.finmana.app.notification.BudgetAlertNotifier;
import com.finmana.app.notification.QuickNoteNotifier;
import com.finmana.app.parser.BalanceParser;
import com.finmana.app.sync.SyncTrigger;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class TransactionRepository {
    private final TransactionDao transactionDao;
    private final CategoryDao categoryDao;
    private final ModelV2Dao modelV2Dao;
    private final BalanceParser parser;
    private final GoogleSheetsSync sheetsSync;
    private final QuickNoteNotifier quickNoteNotifier;
    private final BudgetAlertNotifier budgetAlertNotifier;
    private volatile CategoryVisualCache categoryVisualCache;
    private final ThreadLocal<Boolean> syncInProgress = ThreadLocal.withInitial(() -> false);

    private static final class CategoryVisualCache {
        final Map<String, String> iconKeys;
        final Map<String, String> colors;

        CategoryVisualCache(Map<String, String> iconKeys, Map<String, String> colors) {
            this.iconKeys = iconKeys;
            this.colors = colors;
        }
    }

    public interface SyncProgress {
        void onStep(int step, int total, String msg);
    }

    public TransactionRepository(TransactionDao transactionDao, CategoryDao categoryDao,
                                  ModelV2Dao modelV2Dao, BalanceParser parser,
                                  GoogleSheetsSync sheetsSync, QuickNoteNotifier quickNoteNotifier,
                                  BudgetAlertNotifier budgetAlertNotifier) {
        this.transactionDao = transactionDao;
        this.categoryDao = categoryDao;
        this.modelV2Dao = modelV2Dao;
        this.parser = parser;
        this.sheetsSync = sheetsSync;
        this.quickNoteNotifier = quickNoteNotifier;
        this.budgetAlertNotifier = budgetAlertNotifier;
    }

    /** Rebuilds the phase-1 normalized projection. Call on a background thread. */
    public void rebuildModelV2() {
        try {
            rebuildModelV2Snapshot();
        } catch (RuntimeException e) {
            android.util.Log.w("FinMana-ModelV2", "Unable to rebuild model v2", e);
        }
    }

    private void finishLocalChange() {
        rebuildModelV2();
        enqueueAutoSync();
    }

    private void enqueueAutoSync() {
        // syncAll() also performs local projection/cleanup writes; those must not requeue themselves.
        if (Boolean.TRUE.equals(syncInProgress.get())) return;
        SyncTrigger.onLocalChange(sheetsSync.localizedContext().getApplicationContext());
    }

    private ModelV2Snapshot rebuildModelV2Snapshot() {
        // Deleted legacy rows need not be read because LegacyProjector ignores them.
        List<MoneyTransaction> active = transactionDao.getActiveList();
        for (MoneyTransaction changed : RefundSupport.recompute(active)) {
            // refundedAmount is local derived data; updating it must not dirty the sync revision.
            transactionDao.update(changed);
        }
        ModelV2Snapshot snapshot = LegacyProjector.project(active, modelV2Dao.getAllPeople());
        modelV2Dao.replaceProjection(snapshot);
        if (com.finmana.app.BuildConfig.DEBUG) {
            List<String> problems = com.finmana.app.data.v2.ModelV2Check.compare(
                active, snapshot, java.time.ZoneId.systemDefault());
            android.util.Log.i("FinMana-ModelV2", problems.isEmpty()
                ? "v2 totals equal v9 (" + active.size() + " rows, "
                    + snapshot.debts.size() + " debts, " + snapshot.payments.size()
                    + " payments, " + snapshot.people.size() + " people)"
                : "v2 MISMATCH: " + String.join(" | ", problems));
        }
        return snapshot;
    }

    public List<PersonEntity> getPeople() {
        return modelV2Dao.getAllPeople();
    }

    public List<DebtEntity> getDebts() {
        return modelV2Dao.getAllDebts();
    }

    public List<DebtPaymentEntity> getDebtPayments() {
        return modelV2Dao.getAllPayments();
    }

    /** Reads the persisted v2 model without rebuilding or writing any projection tables. */
    public ModelV2Snapshot loadModelV2() {
        ModelV2Snapshot snapshot = new ModelV2Snapshot();
        snapshot.people.addAll(modelV2Dao.getAllPeople());
        snapshot.debts.addAll(modelV2Dao.getAllDebts());
        snapshot.payments.addAll(modelV2Dao.getAllPayments());
        snapshot.bills.addAll(modelV2Dao.getAllBills());
        snapshot.splits.addAll(modelV2Dao.getAllSplits());

        // ledgerTransactionSyncIds is derived data rather than a v2 table. Reuse the projector's
        // exact ledger selection, but discard that temporary projection and never persist it.
        List<MoneyTransaction> active = transactionDao.getActiveList();
        snapshot.ledgerTransactionSyncIds.addAll(
            LegacyProjector.project(active, snapshot.people).ledgerTransactionSyncIds);
        return snapshot;
    }

    public FinanceCalculatorV2 modelV2Calculator(ModelV2Snapshot snapshot) {
        return new FinanceCalculatorV2(transactionDao.getActiveList(), snapshot);
    }

    /**
     * Renames whole legacy debtParty labels, preserves the person's stable id and remembers the
     * previous name as an alias. Joined legacy labels never have their individual parts rewritten.
     */
    public void renamePerson(String personSyncId, String newName) {
        PersonEntity person = requirePerson(personSyncId);
        String cleanedName = PersonRenamePlanner.cleanName(newName);
        if (cleanedName.isEmpty()) throw new IllegalArgumentException("Person name is required");
        for (PersonEntity other : modelV2Dao.getAllPeople()) {
            if (other.syncId.equals(person.syncId)) continue;
            if (PersonRenamePlanner.sameName(other.displayName, cleanedName)
                    || PersonRenamePlanner.containsName(
                        PersonRenamePlanner.parseAliases(other.aliases), cleanedName)) {
                throw new IllegalArgumentException("Name belongs to another person; merge instead");
            }
        }

        rewriteLegacyPerson(person.displayName, cleanedName);
        List<String> aliases = PersonRenamePlanner.parseAliases(person.aliases);
        aliases.add(person.displayName);
        person.displayName = cleanedName;
        person.normalizedKey = PersonRenamePlanner.normalizedNameKey(cleanedName);
        person.aliases = PersonRenamePlanner.joinAliases(aliases);
        modelV2Dao.updatePersonBySyncId(person.syncId, person.displayName, person.normalizedKey,
            person.aliases, person.legacyGroup);
        finishLocalChange();
    }

    /** Moves all legacy rows and aliases to the destination, then removes the source person. */
    public void mergePeople(String fromSyncId, String intoSyncId) {
        PersonEntity from = requirePerson(fromSyncId);
        PersonEntity into = requirePerson(intoSyncId);
        if (from.syncId.equals(into.syncId)) return;

        rewriteLegacyPerson(from.displayName, into.displayName);
        List<String> aliases = PersonRenamePlanner.parseAliases(into.aliases);
        aliases.addAll(PersonRenamePlanner.parseAliases(from.aliases));
        aliases.add(from.displayName);
        into.aliases = PersonRenamePlanner.joinAliases(aliases);
        modelV2Dao.updatePersonBySyncId(into.syncId, into.displayName, into.normalizedKey,
            into.aliases, into.legacyGroup);
        modelV2Dao.deletePersonBySyncId(from.syncId);
        finishLocalChange();
    }

    public void updatePersonAliases(String personSyncId, List<String> aliases) {
        PersonEntity person = requirePerson(personSyncId);
        modelV2Dao.updatePersonBySyncId(person.syncId, person.displayName, person.normalizedKey,
            PersonRenamePlanner.joinAliases(aliases), person.legacyGroup);
        finishLocalChange();
    }

    private PersonEntity requirePerson(String syncId) {
        PersonEntity person = modelV2Dao.getPersonBySyncId(syncId);
        if (person == null) throw new IllegalArgumentException("Unknown person");
        return person;
    }

    private void rewriteLegacyPerson(String oldName, String newName) {
        java.util.Set<String> changedSplitParents = new java.util.HashSet<>();
        for (Long rowId : modelV2Dao.getLegacyDebtPartyRowIds()) {
            MoneyTransaction row = transactionDao.getById(rowId);
            if (row == null) continue;
            String rewritten = PersonRenamePlanner.rewrittenParty(
                row.debtParty, oldName, newName);
            if (rewritten == null || rewritten.equals(row.debtParty)) continue;
            row.debtParty = rewritten;
            row.synced = false;
            row.localRevision++;
            transactionDao.update(row);
            if (row.isSplitPart()) changedSplitParents.add(row.parentSyncId);
        }
        // Split children are pushed through their top-level legacy row.
        for (String parentSyncId : changedSplitParents) {
            MoneyTransaction parent = transactionDao.getBySyncId(parentSyncId);
            if (parent != null) transactionDao.markSplitForPush(parent);
        }
    }

    private String text(int resourceId, Object... args) {
        return sheetsSync.localizedContext().getString(resourceId, args);
    }

    public LiveData<List<MoneyTransaction>> getActiveTransactions() {
        return transactionDao.observeActive();
    }

    public LiveData<List<MoneyTransaction>> getDeletedTransactions() {
        return transactionDao.observeDeleted();
    }

    public LiveData<List<MoneyTransaction>> getDeletedParts() {
        return transactionDao.observeDeletedParts();
    }

    public LiveData<List<Category>> getCategories() {
        return categoryDao.observeAll();
    }

    public List<Category> getAllCategories() {
        ensureUsedCategoriesExist();
        return categoryDao.getAllList();
    }

    public List<Category> getCategoriesByType(TransactionType type) {
        ensureUsedCategoriesExist();
        return categoryDao.getByType(type.name());
    }

    /** Converts legacy emoji and blank values in the existing emoji column to Lucide keys. */
    public void migrateCategoryIcons() {
        boolean migrated = false;
        for (Category category : categoryDao.getAllList()) {
            String stored = category.emoji == null ? "" : category.emoji.trim();
            if (CategoryIconSet.isKnown(stored)) continue;
            category.emoji = CategoryVisuals.iconKeyFor(stored, category.name);
            category.synced = false;
            categoryDao.update(category);
            migrated = true;
        }
        if (migrated) {
            refreshCategoryVisuals();
            enqueueAutoSync();
        }
    }

    /**
     * Categories typed into transactions (or pulled from the Sheet) used to live only on the
     * transactions; give each one a real category row so it can be managed, renamed and given
     * an icon. Safe to call often: it only inserts names that are missing.
     */
    public void ensureUsedCategoriesExist() {
        java.util.Set<String> known = new java.util.HashSet<>();
        for (Category category : categoryDao.getAllList()) {
            known.add(category.name.trim().toLowerCase(java.util.Locale.ROOT));
        }
        boolean inserted = false;
        for (String name : transactionDao.distinctCategories()) {
            if (name == null) continue;
            String trimmed = name.trim();
            if (trimmed.isEmpty() || MoneyTransaction.SPLIT_CATEGORY.equals(trimmed)) continue;
            String key = trimmed.toLowerCase(java.util.Locale.ROOT);
            if (known.contains(key) || isRemovedCategory(trimmed)) continue;
            Category category = new Category(trimmed);
            category.emoji = CategoryVisuals.suggestIcon(trimmed);
            category.synced = false;
            categoryDao.insert(category);
            known.add(key);
            inserted = true;
        }
        if (inserted) {
            refreshCategoryVisuals();
            enqueueAutoSync();
        }
    }

    public Category findCategory(String name) {
        if (name == null) return null;
        String requested = name.trim();
        for (Category category : categoryDao.getAllList()) {
            if (category.name.equalsIgnoreCase(requested)) return category;
        }
        return null;
    }

    public void insertCategory(Category category) {
        saveCategory(null, category);
    }

    public void saveCategory(String originalName, Category updated) {
        if (updated == null) throw new IllegalArgumentException("Category is required");
        Category original = originalName == null ? null : findCategory(originalName);
        if (originalName != null && original == null) {
            throw new IllegalArgumentException("Unknown category");
        }
        List<String> existingNames = new ArrayList<>();
        for (Category category : categoryDao.getAllList()) existingNames.add(category.name);
        updated.name = CategoryChangePlanner.validateSaveName(
            original == null ? null : original.name, updated.name, existingNames);
        updated.typeStr = CategoryChangePlanner.normalizeType(updated.typeStr);
        updated.emoji = CategoryVisuals.iconKeyFor(updated.emoji, updated.name);
        updated.color = updated.color == null ? "" : updated.color.trim();
        updated.id = original == null ? 0 : original.id;
        updated.synced = false;
        categoryDao.saveWithDependencies(original, updated, transactionDao);
        if (original != null && !original.name.equalsIgnoreCase(updated.name)) {
            rememberRemovedCategory(original.name);
        }
        forgetRemovedCategory(updated.name);
        refreshCategoryVisuals();
        finishLocalChange();
    }

    private static final String REMOVED_CATEGORIES_PREFS = "category_tombstones";
    private static final String REMOVED_CATEGORIES_KEY = "names";

    private android.content.SharedPreferences removedCategoryPrefs() {
        return sheetsSync.localizedContext().getApplicationContext()
            .getSharedPreferences(REMOVED_CATEGORIES_PREFS, android.content.Context.MODE_PRIVATE);
    }

    private static String removedKey(String name) {
        return name == null ? "" : name.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private synchronized void rememberRemovedCategory(String name) {
        java.util.Set<String> names = new java.util.HashSet<>(removedCategoryPrefs()
            .getStringSet(REMOVED_CATEGORIES_KEY, java.util.Collections.emptySet()));
        if (names.add(removedKey(name))) {
            removedCategoryPrefs().edit().putStringSet(REMOVED_CATEGORIES_KEY, names).apply();
        }
    }

    private synchronized void forgetRemovedCategory(String name) {
        java.util.Set<String> names = new java.util.HashSet<>(removedCategoryPrefs()
            .getStringSet(REMOVED_CATEGORIES_KEY, java.util.Collections.emptySet()));
        if (names.remove(removedKey(name))) {
            removedCategoryPrefs().edit().putStringSet(REMOVED_CATEGORIES_KEY, names).apply();
        }
    }

    private synchronized boolean isRemovedCategory(String name) {
        return removedCategoryPrefs()
            .getStringSet(REMOVED_CATEGORIES_KEY, java.util.Collections.emptySet())
            .contains(removedKey(name));
    }

    public void mergeCategories(String fromName, String intoName) {
        String targetName = CategoryChangePlanner.validateMergeNames(fromName, intoName);
        Category from = findCategory(fromName);
        Category into = findCategory(targetName);
        if (from == null || into == null) throw new IllegalArgumentException("Unknown category");
        if (from.id == into.id) return;
        categoryDao.mergeWithDependencies(from, into, transactionDao);
        rememberRemovedCategory(from.name);
        refreshCategoryVisuals();
        finishLocalChange();
    }

    public void deleteCategory(String name, String reassignTo) {
        Category category = findCategory(name);
        if (category == null) return;
        String targetName = CategoryChangePlanner.reassignmentForDelete(category.name, reassignTo);
        Category target = findCategory(targetName);
        if (target == null || target.id == category.id) {
            throw new IllegalArgumentException("Invalid reassignment category");
        }
        categoryDao.deleteWithDependencies(category, target.name, transactionDao);
        rememberRemovedCategory(category.name);
        refreshCategoryVisuals();
        finishLocalChange();
    }

    public Map<String, Integer> categoryUsageCounts() {
        Map<String, Integer> counts = new HashMap<>();
        for (MoneyTransaction transaction : transactionDao.getActiveList()) {
            counts.merge(transaction.category, 1, Integer::sum);
        }
        return counts;
    }

    public Map<String, Long> categoryMonthExpense(java.time.YearMonth month) {
        java.time.ZoneId vietnam = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
        long from = month.atDay(1).atStartOfDay(vietnam).toInstant().toEpochMilli();
        long to = month.plusMonths(1).atDay(1).atStartOfDay(vietnam).toInstant().toEpochMilli();
        return FinanceCalculator.expenseByCategory(transactionDao.getByTimeRange(from, to), false);
    }

    public String categoryIconKey(String name) {
        CategoryVisualCache cache = categoryVisuals();
        String stored = cache.iconKeys.get(categoryLookupKey(name));
        return CategoryVisuals.iconKeyFor(stored, name);
    }

    public String categoryColorKey(String name) {
        CategoryVisualCache cache = categoryVisuals();
        String stored = cache.colors.get(categoryLookupKey(name));
        return CategoryVisuals.colorKeyFor(name, stored);
    }

    private CategoryVisualCache categoryVisuals() {
        CategoryVisualCache cache = categoryVisualCache;
        if (cache == null) {
            synchronized (this) {
                if (categoryVisualCache == null) refreshCategoryVisuals();
                cache = categoryVisualCache;
            }
        }
        return cache;
    }

    private void refreshCategoryVisuals() {
        Map<String, String> iconKeys = new HashMap<>();
        Map<String, String> colors = new HashMap<>();
        for (Category category : categoryDao.getAllList()) {
            String key = categoryLookupKey(category.name);
            iconKeys.put(key, category.emoji == null ? "" : category.emoji);
            colors.put(key, category.color == null ? "" : category.color);
        }
        categoryVisualCache = new CategoryVisualCache(iconKeys, colors);
    }

    private static String categoryLookupKey(String name) {
        return name == null ? "" : name.trim().toLowerCase(java.util.Locale.ROOT);
    }

    public void ingest(String packageName, String appName, String text, long occurredAt) {
        ParsedBalance parsed = parser.parse(packageName, appName, text);
        if (parsed == null) return;
        String fingerprint = sha256(packageName + "|" + text + "|" + (occurredAt / 60_000));
        MoneyTransaction tx = new MoneyTransaction();
        tx.amount = parsed.amount;
        tx.type = parsed.type;
        tx.occurredAt = occurredAt;
        tx.sourcePackage = packageName;
        tx.sourceName = parsed.sourceName;
        tx.rawNotification = text;
        tx.parser = parsed.parser;
        tx.fingerprint = fingerprint;
        // New rows always start as "Chưa phân loại"; suggestions are only shown as hints.
        long id = transactionDao.insert(tx);
        if (id == -1) return;
        tx.id = id;
        // The transaction is already saved: a failing notification must never crash
        // the listener service or stop later steps.
        try {
            budgetAlertNotifier.checkAfterInsert(tx);
        } catch (RuntimeException e) {
            android.util.Log.e("FinMana", "Budget alert failed for tx " + id, e);
        }
        try {
            quickNoteNotifier.show(tx);
        } catch (RuntimeException e) {
            android.util.Log.e("FinMana", "Quick note failed for tx " + id, e);
        }
        finishLocalChange();
    }

    public long insertManual(long amount, TransactionType type, String category,
                             String note, long occurredAt) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.amount = amount;
        transaction.type = type;
        transaction.category = category.trim();
        transaction.note = note == null ? "" : note.trim();
        transaction.occurredAt = occurredAt;
        transaction.sourcePackage = "manual";
        transaction.sourceName = "Thủ công";
        transaction.rawNotification = "";
        transaction.parser = "manual";
        transaction.fingerprint = "manual:" + transaction.syncId;
        transaction.synced = false;
        long id = transactionDao.insert(transaction);
        if (id != -1) finishLocalChange();
        return id;
    }

    /** Creates a payable without involving a bank account. Loans use an excluded INCOME row. */
    public long insertPayable(long amount, String person, String note, long occurredAt,
                              String category, String debtKind) {
        if (amount <= 0 || (!MoneyTransaction.DEBT_KIND_PAYABLE_PAID_FOR_ME.equals(debtKind)
                && !MoneyTransaction.DEBT_KIND_PAYABLE_LOAN.equals(debtKind))) {
            throw new IllegalArgumentException("Invalid payable");
        }
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.amount = amount;
        transaction.type = MoneyTransaction.DEBT_KIND_PAYABLE_LOAN.equals(debtKind)
            ? TransactionType.INCOME : TransactionType.EXPENSE;
        transaction.category = category == null || category.trim().isEmpty()
            ? "Chưa phân loại" : category.trim();
        transaction.note = note == null ? "" : note.trim();
        transaction.occurredAt = occurredAt;
        transaction.sourcePackage = "manual";
        transaction.sourceName = "Thủ công";
        transaction.rawNotification = "";
        transaction.parser = "manual";
        transaction.fingerprint = "manual:" + transaction.syncId;
        transaction.debtParty = DebtNames.displayName(person);
        transaction.debtKind = debtKind;
        transaction.synced = false;
        long id = transactionDao.insert(transaction);
        if (id != -1 && transaction.type == TransactionType.EXPENSE) {
            transaction.id = id;
            budgetAlertNotifier.checkAfterInsert(transaction);
        }
        if (id != -1) finishLocalChange();
        return id;
    }

    /** Applies a reviewed allocation. Multi-debt payments become ordinary split children. */
    public void applyRepayment(long transactionId, RepaymentAllocator.Result allocation) {
        MoneyTransaction current = transactionDao.getById(transactionId);
        if (current == null || current.isSplitPart() || allocation == null
                || allocation.allocations.isEmpty()) return;
        if (allocation.allocations.size() == 1 && allocation.excessAmount == 0) {
            current.reimbursementForSyncId = allocation.allocations.get(0).targetSyncId;
            current.internalTransfer = false;
            current.advancedAmount = 0;
            current.debtParty = "";
            current.debtKind = MoneyTransaction.DEBT_KIND_NONE;
            current.synced = false;
            current.localRevision++;
            transactionDao.update(current);
            quickNoteNotifier.cancel(current.id);
            finishLocalChange();
            return;
        }
        List<SplitDraft> drafts = new ArrayList<>();
        String category = MoneyTransaction.SPLIT_CATEGORY.equals(current.category)
            ? SplitSupport.UNCATEGORIZED : current.category;
        for (RepaymentAllocator.Allocation item : allocation.allocations) {
            SplitDraft draft = new SplitDraft(null, item.allocatedAmount, category, current.note,
                false, "", item.targetSyncId, false);
            drafts.add(draft);
        }
        if (allocation.excessAmount > 0) {
            drafts.add(new SplitDraft(null, allocation.excessAmount, category, current.note,
                false, "", "", false));
        }
        saveSplit(transactionId, current.note, drafts);
    }

    public void update(MoneyTransaction transaction) {
        MoneyTransaction current = transactionDao.getById(transaction.id);
        if (current == null) return;
        current.note = transaction.note == null ? "" : transaction.note.trim();
        if (!current.isSplitParent()) {
            current.category = transaction.category == null ? current.category : transaction.category.trim();
        }
        current.synced = false;
        current.localRevision++;
        transactionDao.update(current);
        transactionDao.markPartsEdited(current.syncId);
        finishLocalChange();
    }

    public void updateFinancialDetails(MoneyTransaction transaction, String note, String category,
                                       long advancedAmount, String debtParty,
                                       String reimbursementForSyncId, boolean internalTransfer,
                                       String accountFrom, String accountTo) {
        // The bottom sheet reconstructs a partial entity from Bundle arguments. Always
        // reload the complete row so fields omitted there (and all split fields) survive.
        MoneyTransaction current = transactionDao.getById(transaction.id);
        if (current == null) return;
        current.note = note == null ? "" : note.trim();
        if (current.isSplitParent()) {
            current.synced = false;
            current.localRevision++;
            transactionDao.update(current);
            transactionDao.markPartsEdited(current.syncId);
            finishLocalChange();
            return;
        }
        current.category = category == null ? current.category : category.trim();
        // Payable rows originate in the dedicated debt editor; this sheet cannot change their kind.
        if (!current.isPayable()) {
            current.debtKind = transaction.debtKind == null
                ? MoneyTransaction.DEBT_KIND_NONE : transaction.debtKind;
        }
        current.internalTransfer = internalTransfer;
        current.advancedAmount = current.type == TransactionType.EXPENSE && !internalTransfer
            ? Math.max(0, Math.min(advancedAmount, current.amount)) : 0;
        current.debtParty = current.isPayable() ? current.debtParty
            : current.advancedAmount > 0 && debtParty != null ? debtParty.trim() : "";
        current.reimbursementForSyncId = !internalTransfer && reimbursementForSyncId != null
            ? reimbursementForSyncId.trim() : "";
        if (current.isRepayment()) current.advancedAmount = 0;
        current.accountFrom = internalTransfer && accountFrom != null ? accountFrom.trim() : "";
        current.accountTo = internalTransfer && accountTo != null ? accountTo.trim() : "";
        current.synced = false;
        current.localRevision++;
        transactionDao.update(current);
        finishLocalChange();
    }

    public MoneyTransaction getById(long id) {
        return transactionDao.getById(id);
    }

    public void updateQuickNote(long id, String note, String category) {
        MoneyTransaction current = transactionDao.getById(id);
        if (current == null) return;
        current.note = note == null ? "" : note.trim();
        if (!current.isSplitParent()) current.category = category == null ? current.category : category.trim();
        current.synced = false;
        current.localRevision++;
        transactionDao.update(current);
        transactionDao.markPartsEdited(current.syncId);
        finishLocalChange();
    }

    public void updateNote(long id, String note) {
        transactionDao.updateNote(id, note == null ? "" : note.trim());
        MoneyTransaction current = transactionDao.getById(id);
        if (current != null && current.isSplitParent()) transactionDao.markPartsEdited(current.syncId);
        finishLocalChange();
    }

    public void updateCategory(long id, String category) {
        MoneyTransaction current = transactionDao.getById(id);
        if (current == null || current.isSplitParent()) return;
        transactionDao.updateCategory(id, category == null ? current.category : category.trim());
        finishLocalChange();
    }

    public List<MoneyTransaction> getParts(String parentSyncId) {
        return transactionDao.getParts(parentSyncId);
    }

    public void softDelete(long id) {
        MoneyTransaction current = transactionDao.getById(id);
        if (current == null) return;
        transactionDao.softDeleteWithParts(current, System.currentTimeMillis());
        finishLocalChange();
    }

    public void restore(long id) {
        MoneyTransaction current = transactionDao.getById(id);
        if (current == null) return;
        transactionDao.restoreWithParts(current);
        finishLocalChange();
    }

    public void permanentDelete(MoneyTransaction transaction) {
        MoneyTransaction current = transactionDao.getById(transaction.id);
        if (current == null) return;
        transactionDao.deleteWithParts(current);
        finishLocalChange();
    }

    public void purgeOldDeleted(int daysOld) {
        long cutoff = System.currentTimeMillis() - (daysOld * 86_400_000L);
        List<MoneyTransaction> deleted = transactionDao.getDeletedList();
        for (MoneyTransaction parent : deleted) {
            if (parent.deletedAt != null && parent.deletedAt < cutoff) {
                transactionDao.deleteParts(parent.syncId);
            }
        }
        transactionDao.purgeOldDeleted(cutoff);
        transactionDao.purgeOrphanParts();
        rebuildModelV2();
    }

    /** Atomically saves a split and keeps the IDs of retained parts stable. */
    public void saveSplit(long parentId, String parentNote, List<SplitDraft> drafts) {
        MoneyTransaction parent = transactionDao.getById(parentId);
        if (parent == null || parent.internalTransfer || parent.isSplitPart() || parent.isPayable()) return;
        if (parent.advancedAmount > 0) {
            boolean advanceAssigned = false;
            for (SplitDraft draft : drafts) {
                if (draft.advance && draft.amount > 0) advanceAssigned = true;
            }
            if (!advanceAssigned) {
                throw new IllegalArgumentException(text(R.string.error_split_advance_required));
            }
        }
        List<MoneyTransaction> previous = transactionDao.getParts(parent.syncId);
        Map<String, MoneyTransaction> previousById = new HashMap<>();
        List<String> oldRepaymentTargets = new ArrayList<>();
        oldRepaymentTargets.add(parent.syncId);
        java.util.Set<String> retainedPartIds = new java.util.HashSet<>();
        for (SplitDraft draft : drafts) {
            if (draft.syncId != null && !draft.syncId.isEmpty()) retainedPartIds.add(draft.syncId);
        }
        for (MoneyTransaction part : previous) {
            previousById.put(part.syncId, part);
            // Retained IDs stay attached to their original per-person repayments.
            if (!retainedPartIds.contains(part.syncId)) oldRepaymentTargets.add(part.syncId);
        }
        List<MoneyTransaction> changedBudgetParts = new ArrayList<>();

        parent.note = parentNote == null ? "" : parentNote.trim();
        parent.category = MoneyTransaction.SPLIT_CATEGORY;
        parent.advancedAmount = 0;
        parent.debtParty = "";
        parent.reimbursementForSyncId = "";
        parent.debtKind = MoneyTransaction.DEBT_KIND_NONE;
        parent.internalTransfer = false;
        parent.accountFrom = "";
        parent.accountTo = "";
        parent.deleted = false;
        parent.deletedAt = null;
        parent.synced = false;

        List<MoneyTransaction> parts = new ArrayList<>();
        for (int i = 0; i < drafts.size(); i++) {
            SplitDraft draft = drafts.get(i);
            MoneyTransaction old = draft.syncId == null ? null : previousById.get(draft.syncId);
            long previousAmount = old == null ? 0 : old.amount;
            String previousCategory = old == null ? null : old.category;
            MoneyTransaction part = old == null ? new MoneyTransaction() : old;
            if (old == null) part.syncId = java.util.UUID.randomUUID().toString();
            part.parentSyncId = parent.syncId;
            part.splitPosition = i;
            part.splitTotal = 0;
            part.amount = Math.max(0, draft.amount);
            part.type = parent.type;
            part.occurredAt = parent.occurredAt;
            part.sourcePackage = parent.sourcePackage;
            part.sourceName = parent.sourceName;
            part.rawNotification = "";
            part.parser = "split";
            part.fingerprint = "split:" + part.syncId;
            part.synced = false;
            part.deleted = false;
            part.deletedAt = null;
            part.internalTransfer = false;
            part.accountFrom = "";
            part.accountTo = "";
            part.category = draft.category == null || draft.category.trim().isEmpty()
                ? SplitSupport.UNCATEGORIZED : draft.category.trim();
            part.note = draft.note == null ? "" : draft.note.trim();
            long requestedAdvance = draft.advancedAmount > 0 ? draft.advancedAmount : part.amount;
            part.advancedAmount = parent.type == TransactionType.EXPENSE && draft.advance
                ? Math.min(part.amount, Math.max(0, requestedAdvance)) : 0;
            part.debtParty = part.advancedAmount > 0 && draft.debtParty != null
                ? draft.debtParty.trim() : "";
            part.reimbursementForSyncId = draft.reimbursementFor != null
                ? draft.reimbursementFor.trim() : "";
            if (part.isRepayment()) part.advancedAmount = 0;
            part.debtKind = MoneyTransaction.DEBT_KIND_NONE;
            parts.add(part);
            if (old == null || SplitSupport.budgetChanged(previousCategory, previousAmount,
                    part.category, part.amount)) {
                changedBudgetParts.add(part);
            }
        }
        transactionDao.saveSplitWithRepayments(parent, parts, oldRepaymentTargets,
            SplitSupport.repaymentSplitTarget(parts, parent.syncId));
        for (MoneyTransaction part : changedBudgetParts) budgetAlertNotifier.checkAfterInsert(part);
        quickNoteNotifier.cancel(parent.id);
        finishLocalChange();
    }

    public boolean unsplit(long parentId) {
        MoneyTransaction parent = transactionDao.getById(parentId);
        if (parent == null || !parent.isSplitParent()) return false;
        List<MoneyTransaction> parts = transactionDao.getParts(parent.syncId);
        String category = SplitSupport.UNCATEGORIZED;
        long largest = -1;
        List<String> partSyncIds = new ArrayList<>();
        for (MoneyTransaction part : parts) {
            partSyncIds.add(part.syncId);
            if (part.amount > largest) {
                largest = part.amount;
                category = part.category;
            }
        }
        SplitSupport.consolidateRepaymentDetails(parent, parts);
        transactionDao.unsplit(parent, category, partSyncIds, true);
        finishLocalChange();
        return true;
    }

    public synchronized SyncResult syncAll(SyncProgress progress) throws Exception {
        if (BuildConfig.DEMO_MODE) return new SyncResult(sheetsSync.localizedContext());
        syncInProgress.set(true);
        int totalSteps = 8;
        sheetsSync.beginSync(message -> progress.onStep(0, totalSteps, message));
        try {
        String token = sheetsSync.token();
        SyncResult result = new SyncResult(sheetsSync.localizedContext());

        int currentYear = Calendar.getInstance().get(Calendar.YEAR);
        java.util.Set<Integer> modelV2Years = new java.util.LinkedHashSet<>();
        modelV2Years.add(currentYear);
        int step = 0;

        step++; progress.onStep(step, totalSteps,
            text(R.string.sync_step_create_spreadsheet, currentYear));
        boolean created = sheetsSync.ensureYearlySpreadsheet(token, currentYear);
        if (created) transactionDao.resetAllSynced();

        step++; progress.onStep(step, totalSteps,
            text(R.string.sync_step_pull_transactions, currentYear));
        List<GoogleSheetsSync.SheetRow> sheetRows = sheetsSync.pullTransactions(token, currentYear);
        sheetsSync.writeBackSyncIds(token, currentYear, sheetRows);

        step++; progress.onStep(step, totalSteps,
            text(R.string.sync_step_merge_transactions, currentYear));
        Map<String, String> currentSplitAliases = mergeSheetRows(sheetRows, result);
        Map<String, String> previousSplitAliases = new LinkedHashMap<>();

        List<String[]> sheetCats = sheetsSync.pullCategories(token, currentYear);
        mergePulledCategories(sheetCats, result, true);

        int prevYear = currentYear - 1;
        modelV2Years.add(prevYear);
        List<GoogleSheetsSync.SheetRow> prevRows = new ArrayList<>();
        step++; progress.onStep(step, totalSteps,
            text(R.string.sync_step_pull_transactions, prevYear));
        try {
            sheetsSync.ensureYearlySpreadsheet(token, prevYear);
            prevRows = sheetsSync.pullTransactions(token, prevYear);
            sheetsSync.writeBackSyncIds(token, prevYear, prevRows);
            previousSplitAliases = mergeSheetRows(prevRows, result);
            List<String[]> prevCats = sheetsSync.pullCategories(token, prevYear);
            mergePulledCategories(prevCats, result, false);
        } catch (Exception e) {
            android.util.Log.w("FinMana-Sync", text(R.string.sync_prev_year_skipped), e);
        }

        step++; progress.onStep(step, totalSteps, text(R.string.sync_step_sync_splits));
        List<GoogleSheetsSync.SplitSyncRow> currentSplitRows =
            sheetsSync.pullSplitRows(token, currentYear);
        mergeSplitRows(currentSplitRows, currentYear, result, sheetRows, currentSplitAliases,
            sheetsSync.getInvalidSplitParentIds(currentYear));
        try {
            mergeSplitRows(sheetsSync.pullSplitRows(token, prevYear), prevYear, result,
                prevRows, previousSplitAliases, sheetsSync.getInvalidSplitParentIds(prevYear));
        } catch (Exception e) {
            android.util.Log.w("FinMana-Sync", text(R.string.sync_prev_year_split_skipped), e);
        }
        List<MoneyTransaction> splitUnsynced = transactionDao.unsynced();
        Map<String, List<MoneyTransaction>> desiredParts = new LinkedHashMap<>();
        for (MoneyTransaction tx : splitUnsynced) {
            if (!tx.deleted && !tx.isSplitPart()) {
                desiredParts.put(tx.syncId, transactionDao.getParts(tx.syncId));
            }
        }
        Map<String, String> splitAliases = new LinkedHashMap<>(previousSplitAliases);
        splitAliases.putAll(currentSplitAliases);
        sheetsSync.pushSplitTransactions(token, splitUnsynced, desiredParts, splitAliases);

        step++; progress.onStep(step, totalSteps, text(R.string.sync_step_push_transactions));
        List<MoneyTransaction> unsynced = transactionDao.unsynced();
        List<MoneyTransaction> toPush = new java.util.ArrayList<>();
        for (MoneyTransaction tx : unsynced) {
            if (!tx.deleted) {
                toPush.add(tx);
                Calendar occurredAt = Calendar.getInstance();
                occurredAt.setTimeInMillis(tx.occurredAt);
                modelV2Years.add(occurredAt.get(Calendar.YEAR));
            }
        }
        if (!toPush.isEmpty()) {
            // Đánh dấu synced ngay khi từng giao dịch push thành công để push dở
            // dang (vd: hết quota giữa chừng) không phải quét lại từ đầu lần sau.
            sheetsSync.pushTransactions(token, toPush, tx -> {
                int marked = transactionDao.markSynced(tx.id, tx.localRevision);
                if (marked > 0 && tx.isSplitParent()) {
                    transactionDao.markPartsSynced(tx.syncId, tx.localRevision);
                }
            });
            result.pushed = toPush.size();
        }

        step++; progress.onStep(step, totalSteps, text(R.string.sync_step_sync_categories));
        List<Category> allCategories = categoryDao.getAllList();
        List<Category> catsToPush = new java.util.ArrayList<>();
        for (Category cat : allCategories) {
            if (!cat.synced) catsToPush.add(cat);
        }
        // Full replacement propagates edits and removes renamed/deleted rows remotely.
        sheetsSync.pushCategories(token, allCategories);
        for (int year = currentYear; year <= currentYear + 1; year++) {
            if (!sheetsSync.settingsStore.getSpreadsheetIdForYear(year).isEmpty()) {
                modelV2Years.add(year);
            }
        }
        for (Category cat : catsToPush) {
            categoryDao.markSynced(cat.name, cat.typeStr);
        }
        result.categoriesPushed = catsToPush.size();
        sheetsSync.pushHelper(token, categoryDao.getAllList(), transactionDao.getActiveList());

        step++; progress.onStep(step, totalSteps, text(R.string.sync_step_sync_model_v2));
        purgeOldDeleted(30);
        ModelV2Snapshot snapshot = null;
        FinanceCalculatorV2 calculator = null;
        try {
            snapshot = rebuildModelV2Snapshot();
            calculator = new FinanceCalculatorV2(transactionDao.getActiveList(), snapshot);
        } catch (Exception e) {
            reportModelV2SyncFailure(progress, totalSteps, e);
        }
        if (snapshot != null) {
            for (Integer year : modelV2Years) {
                try {
                    if (!sheetsSync.settingsStore.isModelV2SheetBackedUp(year)) {
                        sheetsSync.backupSpreadsheet(token, year);
                        sheetsSync.settingsStore.setModelV2SheetBackedUp(year);
                    }
                    sheetsSync.pushModelV2(token, year, snapshot, calculator);
                } catch (Exception e) {
                    reportModelV2SyncFailure(progress, totalSteps, e);
                }
            }
        }

        progress.onStep(0, totalSteps, sheetsSync.getSyncStats().summary());
        return result;
        } finally {
            syncInProgress.remove();
            sheetsSync.endSync();
        }
    }

    private void reportModelV2SyncFailure(SyncProgress progress, int totalSteps, Exception error) {
        GoogleSheetsSync.SyncStats stats = sheetsSync.getSyncStats();
        synchronized (stats) { stats.errors++; }
        String message = text(R.string.sync_model_v2_failed);
        android.util.Log.w("FinMana-Sync", message, error);
        String detail = error.getMessage();
        progress.onStep(0, totalSteps, detail == null || detail.isEmpty() ? message
            : text(R.string.sync_log_error_with_detail, message, detail));
    }

    /** Returns old split-parent IDs mapped to IDs adopted from matching month rows. */
    private Map<String, String> mergeSheetRows(List<GoogleSheetsSync.SheetRow> rows,
                                               SyncResult result) {
        Map<String, String> splitAliases = new LinkedHashMap<>();
        // Local rows that some Sheet row references by its own syncId must never be "matched"
        // by a different Sheet row (that caused syncIds to flip-flop on every sync and hid
        // real transactions with the same amount on the same day).
        java.util.Set<String> claimed = new java.util.HashSet<>();
        for (GoogleSheetsSync.SheetRow sr : rows) {
            if (sr.syncId != null && !sr.syncId.isEmpty()) claimed.add(sr.syncId);
        }
        for (GoogleSheetsSync.SheetRow sr : rows) {
            MoneyTransaction existing = transactionDao.getBySyncId(sr.syncId);
            if (existing == null) {
                existing = findMatchingLocal(sr.amount, sr.type, sr.occurredAt, claimed);
                if (existing != null) claimed.add(existing.syncId);
            }
            if (existing != null) {
                boolean split = existing.isSplitParent();
                if (split && !existing.syncId.equals(sr.syncId)) {
                    String oldSyncId = existing.syncId;
                    transactionDao.rekeySplitParent(existing, sr.syncId, sr.split);
                    splitAliases.put(oldSyncId, sr.syncId);
                }
                // A pending local edit wins over the remote copy and is pushed later.
                if (!existing.synced) {
                    if (!existing.syncId.equals(sr.syncId) && !split) {
                        transactionDao.rekeyOrdinary(existing, sr.syncId);
                    }
                    continue;
                }
                String difference = MergeFieldComparator.firstDifference(existing, sr, split);
                boolean changed = difference != null;
                boolean amountChanged = existing.amount != sr.amount;
                if (!existing.syncId.equals(sr.syncId) && !split) {
                    transactionDao.rekeyOrdinary(existing, sr.syncId);
                }
                if (amountChanged) existing.amount = sr.amount;
                // The Sheet is the source of truth for synced rows, including the time
                // (Sheet times have second precision, so ignore sub-second differences).
                boolean pushPreciseTime = false;
                if (!split && MergeFieldComparator.sheetTimeDiffers(existing.occurredAt, sr.occurredAt)) {
                    existing.occurredAt = sr.occurredAt;
                } else if (!split && Math.abs(existing.occurredAt - sr.occurredAt) >= 1000) {
                    // Sheet only has the date (00:00:00): keep the precise local time and
                    // write it back to the Sheet on the push step of this sync.
                    pushPreciseTime = true;
                }
                if (existing.type != sr.type) existing.type = sr.type;
                if (!split) {
                    if (!existing.category.equals(sr.category)) existing.category = sr.category;
                    if (!existing.note.equals(sr.note)) existing.note = sr.note;
                    if (!existing.sourceName.equals(sr.sourceName)) existing.sourceName = sr.sourceName;
                    if (!existing.parser.equals(sr.parser)) existing.parser = sr.parser;
                    if (!existing.sourcePackage.equals(sr.sourcePackage)) existing.sourcePackage = sr.sourcePackage;
                    if (!existing.rawNotification.equals(sr.rawNotification)) existing.rawNotification = sr.rawNotification;
                    if (existing.advancedAmount != sr.advancedAmount) existing.advancedAmount = sr.advancedAmount;
                    if (!existing.debtParty.equals(sr.debtParty)) existing.debtParty = sr.debtParty;
                    if (!existing.reimbursementForSyncId.equals(sr.reimbursementForSyncId)) {
                        existing.reimbursementForSyncId = sr.reimbursementForSyncId;
                    }
                    if (!existing.debtKind.equals(sr.debtKind)) existing.debtKind = sr.debtKind;
                    if (existing.internalTransfer != sr.internalTransfer) {
                        existing.internalTransfer = sr.internalTransfer;
                    }
                    if (!existing.accountFrom.equals(sr.accountFrom)) existing.accountFrom = sr.accountFrom;
                    if (!existing.accountTo.equals(sr.accountTo)) existing.accountTo = sr.accountTo;
                }
                if (pushPreciseTime) {
                    existing.synced = false;
                    existing.localRevision++;
                    transactionDao.update(existing);
                    continue;
                }
                if (changed) {
                    existing.synced = true;
                    transactionDao.update(existing);
                    if (split && amountChanged) {
                        transactionDao.recomputeSplitTotal(existing.syncId);
                        long allocated = 0;
                        for (MoneyTransaction part : transactionDao.getParts(existing.syncId)) {
                            allocated += part.amount;
                        }
                        existing.splitTotal = allocated;
                    }
                    result.markUpdated(existing.syncId, difference);
                }
            } else {
                MoneyTransaction tx = new MoneyTransaction();
                tx.syncId = sr.syncId;
                tx.amount = sr.amount;
                tx.type = sr.type;
                tx.occurredAt = sr.occurredAt;
                tx.sourcePackage = sr.sourcePackage;
                tx.sourceName = sr.sourceName;
                tx.rawNotification = sr.rawNotification;
                tx.note = sr.note;
                tx.category = sr.category;
                tx.parser = sr.parser;
                tx.fingerprint = sha256(tx.syncId);
                tx.synced = true;
                tx.advancedAmount = sr.advancedAmount;
                tx.debtParty = sr.debtParty;
                tx.reimbursementForSyncId = sr.reimbursementForSyncId;
                tx.debtKind = sr.debtKind;
                tx.internalTransfer = sr.internalTransfer;
                tx.accountFrom = sr.accountFrom;
                tx.accountTo = sr.accountTo;
                long insertedId = transactionDao.insert(tx);
                if (insertedId == -1) {
                    // The fingerprint can already belong to an older local row (e.g. one whose
                    // syncId was rewritten by an earlier sync); use a distinct one instead of
                    // silently dropping a real transaction.
                    tx.fingerprint = sha256("sheet-row|" + tx.syncId + "|" + tx.occurredAt);
                    insertedId = transactionDao.insert(tx);
                }
                if (insertedId != -1) result.pulled++;
            }
        }
        return splitAliases;
    }

    private void mergeSplitRows(List<GoogleSheetsSync.SplitSyncRow> rows, int year,
                                SyncResult result, List<GoogleSheetsSync.SheetRow> monthRows,
                                Map<String, String> splitAliases,
                                java.util.Set<String> invalidParentIds) {
        Map<String, List<MoneyTransaction>> remoteByParent = new LinkedHashMap<>();
        java.util.Set<String> invalid = new java.util.LinkedHashSet<>(invalidParentIds);
        for (String oldId : invalidParentIds) {
            String newId = splitAliases.get(oldId);
            if (newId != null) invalid.add(newId);
        }
        for (GoogleSheetsSync.SplitSyncRow row : rows) {
            MoneyTransaction part = row.transaction;
            String parentId = splitAliases.getOrDefault(part.parentSyncId, part.parentSyncId);
            part.parentSyncId = parentId;
            remoteByParent.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(part);
        }
        for (List<MoneyTransaction> parts : remoteByParent.values()) {
            parts.sort((a, b) -> Integer.compare(a.splitPosition, b.splitPosition));
        }
        Map<String, GoogleSheetsSync.SheetRow> monthByParent = new HashMap<>();
        for (GoogleSheetsSync.SheetRow row : monthRows) monthByParent.put(row.syncId, row);

        java.util.Set<String> parentsToCheck = new java.util.LinkedHashSet<>(remoteByParent.keySet());
        Calendar start = Calendar.getInstance();
        start.clear();
        start.set(year, Calendar.JANUARY, 1);
        Calendar end = (Calendar) start.clone();
        end.add(Calendar.YEAR, 1);
        for (MoneyTransaction local : transactionDao.getByTimeRange(
                start.getTimeInMillis(), end.getTimeInMillis())) {
            if (local.isSplitParent() && local.synced) parentsToCheck.add(local.syncId);
        }

        for (String parentId : parentsToCheck) {
            if (invalid.contains(parentId)) {
                android.util.Log.w("FinMana-Sync",
                    text(R.string.sync_skip_invalid_split, parentId));
                continue;
            }
            MoneyTransaction parent = transactionDao.getBySyncId(parentId);
            if (parent == null) continue;
            List<MoneyTransaction> remote = remoteByParent.get(parentId);
            List<MoneyTransaction> localParts = transactionDao.getParts(parent.syncId);
            int remoteCount = remote == null ? 0 : remote.size();
            GoogleSheetsSync.SheetRow monthRow = monthByParent.get(parentId);
            // Missing month rows are treated conservatively as still split.
            boolean remoteStillSplit = monthRow == null || monthRow.split;
            boolean differs = remoteCount > 0
                && !MergeFieldComparator.sameSplitParts(localParts, remote);
            SplitMergeDecision action = SplitMergeDecision.decide(true, parent.synced,
                parent.isSplitParent(), remoteCount, remoteStillSplit, differs);
            if (action == SplitMergeDecision.LOCAL_WINS
                    || action == SplitMergeDecision.NO_CHANGE
                    || action == SplitMergeDecision.SKIP) continue;
            if (action == SplitMergeDecision.MARK_UNSYNCED) {
                transactionDao.markSplitForPush(parent);
                continue;
            }
            if (action == SplitMergeDecision.UNSPLIT_LOCAL) {
                List<String> partIds = new ArrayList<>();
                for (MoneyTransaction part : localParts) partIds.add(part.syncId);
                SplitSupport.consolidateRepaymentDetails(parent, localParts);
                parent.synced = true;
                String category = monthRow == null ? SplitSupport.UNCATEGORIZED : monthRow.category;
                transactionDao.unsplit(parent, category, partIds, false);
                result.markUpdated(parent.syncId);
                continue;
            }

            parent.category = MoneyTransaction.SPLIT_CATEGORY;
            parent.advancedAmount = 0;
            parent.debtParty = "";
            parent.reimbursementForSyncId = "";
            parent.internalTransfer = false;
            parent.accountFrom = "";
            parent.accountTo = "";
            parent.synced = true;
            for (MoneyTransaction part : remote) {
                part.type = parent.type;
                part.occurredAt = parent.occurredAt;
                part.sourcePackage = parent.sourcePackage;
                part.sourceName = parent.sourceName;
                part.rawNotification = "";
                part.parser = "split";
                part.fingerprint = "split:" + part.syncId;
                part.parentSyncId = parent.syncId;
                part.synced = true;
                part.deleted = false;
                part.deletedAt = null;
                part.internalTransfer = false;
                part.splitTotal = 0;
                part.id = 0;
            }
            transactionDao.replaceSplit(parent, remote);
            transactionDao.setPartsSynced(parent.syncId, true);
            result.markUpdated(parent.syncId);
        }
    }

    private void mergePulledCategories(List<String[]> rows, SyncResult result,
                                       boolean updateExisting) {
        for (String[] row : rows) {
            if (row == null || row.length == 0 || row[0] == null || row[0].trim().isEmpty()) {
                continue;
            }
            String name = row[0].trim();
            // A category the user renamed, merged or deleted here must not come back from an
            // older copy on a Sheet (sync pulls before it pushes, and last year's sheet is never
            // rewritten).
            if (isRemovedCategory(name)) continue;
            String iconKey = CategoryVisuals.iconKeyFor(
                row.length > 2 && row[2] != null ? row[2].trim() : "", name);
            String color = row.length > 3 && row[3] != null ? row[3].trim() : "";
            Category existing = findCategory(name);
            if (existing == null) {
                Category category = new Category(name);
                category.typeStr = CategoryChangePlanner.normalizeType(
                    row.length > 1 ? row[1] : null);
                category.emoji = iconKey;
                category.color = color;
                category.synced = true;
                categoryDao.insert(category);
                result.categoriesPulled++;
            } else if (updateExisting && existing.synced
                    && (!existing.emoji.equals(iconKey) || !existing.color.equals(color))) {
                // Pending local edits win; otherwise current-year visual metadata comes from Sheets.
                existing.emoji = iconKey;
                existing.color = color;
                categoryDao.update(existing);
                result.categoriesPulled++;
            }
        }
        refreshCategoryVisuals();
    }

    /**
     * Finds an unsynced-by-id local copy of a Sheet row: same amount and type, same calendar day
     * in Vietnam time, not claimed by another Sheet row, closest in time.
     */
    private MoneyTransaction findMatchingLocal(long amount, TransactionType type, long occurredAt,
                                               java.util.Set<String> claimed) {
        java.util.Calendar day = java.util.Calendar.getInstance(
            java.util.TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        day.setTimeInMillis(occurredAt);
        day.set(java.util.Calendar.HOUR_OF_DAY, 0);
        day.set(java.util.Calendar.MINUTE, 0);
        day.set(java.util.Calendar.SECOND, 0);
        day.set(java.util.Calendar.MILLISECOND, 0);
        long dayStart = day.getTimeInMillis();
        long dayEnd = dayStart + 86_400_000L;
        MoneyTransaction best = null;
        for (MoneyTransaction tx : transactionDao.getByTimeRange(dayStart, dayEnd)) {
            if (tx.amount != amount || tx.type != type || tx.isSplitPart() || tx.isPayable()
                    || tx.sourcePackage.equals("sheet") || claimed.contains(tx.syncId)) {
                continue;
            }
            if (best == null || Math.abs(tx.occurredAt - occurredAt)
                    < Math.abs(best.occurredAt - occurredAt)) {
                best = tx;
            }
        }
        return best;
    }

    private String sha256(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes());
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static class SyncResult {
        private final Context context;
        public int pushed = 0;
        public int pulled = 0;
        public int updated = 0;
        public int categoriesPushed = 0;
        public int categoriesPulled = 0;
        private final java.util.Set<String> updatedIds = new java.util.LinkedHashSet<>();

        public SyncResult() {
            this(null);
        }

        SyncResult(Context context) {
            this.context = context;
        }

        /** syncId prefix + first differing field, so the sync report can explain each update. */
        public final java.util.List<String> updateDetails = new java.util.ArrayList<>();

        public void markUpdated(String syncId) {
            markUpdated(syncId, null);
        }

        public void markUpdated(String syncId, String field) {
            if (syncId != null && updatedIds.add(syncId)) {
                updated++;
                if (field != null && updateDetails.size() < 10) {
                    String shortId = syncId.length() > 8 ? syncId.substring(0, 8) : syncId;
                    updateDetails.add(shortId + ": " + field);
                }
            }
        }

        private Context localizedContext() {
            return AppLocale.localizedContext(context);
        }

        private String quantity(int resourceId, int count) {
            return localizedContext().getResources().getQuantityString(resourceId, count, count);
        }

        public String summary() {
            // The no-context constructor is used by local JVM tests; production results always
            // carry the repository's localized application context.
            if (context == null) return legacySummary();
            if (pushed == 0 && pulled == 0 && updated == 0
                    && categoriesPushed == 0 && categoriesPulled == 0) {
                return localizedContext().getString(R.string.sync_result_no_changes);
            }
            String details = updateDetails.isEmpty() ? "" : localizedContext().getString(
                R.string.sync_update_details_format, String.join("; ", updateDetails));
            return localizedContext().getString(R.string.sync_result_summary,
                quantity(R.plurals.sync_pushed_transactions, pushed),
                quantity(R.plurals.sync_pulled_transactions, pulled),
                quantity(R.plurals.sync_updated_transactions, updated),
                quantity(R.plurals.sync_pushed_categories, categoriesPushed),
                quantity(R.plurals.sync_pulled_categories, categoriesPulled), details);
        }

        private String legacySummary() {
            StringBuilder sb = new StringBuilder();
            if (pushed > 0) sb.append("Đã đẩy ").append(pushed).append(" gd");
            if (pulled > 0) {
                if (sb.length() > 0) sb.append(", ");
                sb.append("Kéo ").append(pulled).append(" gd từ Sheet");
            }
            if (updated > 0) {
                if (sb.length() > 0) sb.append(", ");
                sb.append("Cập nhật ").append(updated).append(" gd");
                if (!updateDetails.isEmpty()) {
                    sb.append(" (").append(String.join("; ", updateDetails)).append(")");
                }
            }
            if (categoriesPulled > 0) {
                if (sb.length() > 0) sb.append(", ");
                sb.append("Kéo ").append(categoriesPulled).append(" danh mục");
            }
            if (sb.length() == 0) sb.append("Không có thay đổi mới");
            return sb.toString();
        }
    }
}
