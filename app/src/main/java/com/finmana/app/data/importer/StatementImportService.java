package com.finmana.app.data.importer;

import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import com.finmana.app.FinManaApplication;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.sync.SyncTrigger;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Reads, previews and commits statement imports. Methods perform I/O and must run off the UI thread. */
public class StatementImportService {
    private final FinManaApplication app;
    private final ZoneId zoneId;

    public StatementImportService(FinManaApplication app) {
        this(app, ZoneId.systemDefault());
    }

    StatementImportService(FinManaApplication app, ZoneId zoneId) {
        this.app = app;
        this.zoneId = zoneId;
    }

    public Preview load(Uri uri, boolean allowAi) throws IOException {
        String fileName = displayName(uri);
        String mime = app.getContentResolver().getType(uri);
        List<List<String>> rows;
        try (InputStream stream = app.getContentResolver().openInputStream(uri)) {
            if (stream == null) throw new IOException("Cannot open statement");
            rows = readRows(stream, fileName, mime);
        }

        StatementLayout layout = StatementLayoutDetector.detect(rows, fileName);
        boolean usedAi = false;
        if (layout == null && allowAi) {
            layout = new AiStatementMapper(app.getSettingsStore()).map(rows, fileName, zoneId);
            usedAi = layout != null;
        }
        if (layout == null) return null;

        List<StatementEntry> entries = StatementRowParser.parse(rows, layout, zoneId);
        Set<String> ownerNames = ownerNames(rows, layout.headerRow);
        return createPreview(layout.bankKey, layout, entries, usedAi, ownerNames);
    }

    public Preview rematch(Preview preview, String bankKey) {
        if (preview == null) return null;
        return createPreview(normalizeBank(bankKey), preview.layout, preview.entries,
            preview.usedAi, preview.ownerNames);
    }

    private Preview createPreview(String bankKey, StatementLayout layout,
                                  List<StatementEntry> entries, boolean usedAi,
                                  Set<String> ownerNames) {
        String bankPackage = StatementBanks.notificationPackage(bankKey);
        List<MoneyTransaction> existing = app.getDatabase().transactionDao().getActiveList();
        StatementMatcher.MatchResult result = StatementMatcher.match(
            entries, existing, bankPackage, bankKey);
        InternalTransferPlanner.Plan internalPlan = InternalTransferPlanner.plan(
            entries, result.matchedTransactions, existing, ownerNames, bankKey);
        List<MonthStat> months = monthStats(entries, result);
        long from = 0;
        long to = 0;
        for (StatementEntry entry : entries) {
            if (from == 0 || entry.occurredAt < from) from = entry.occurredAt;
            if (entry.occurredAt > to) to = entry.occurredAt;
        }
        return new Preview(bankKey, layout, entries, result, months, from, to, usedAi,
            ownerNames, internalPlan);
    }

    private Set<String> ownerNames(List<List<String>> rows, int headerRow) {
        Set<String> names = new LinkedHashSet<>();
        String stored = app.getSettingsStore().get().ownerNames;
        if (stored != null) {
            for (String name : stored.split("\\|")) {
                String normalized = TextNorm.norm(name);
                if (!normalized.isEmpty()) names.add(normalized);
            }
        }
        names.addAll(StatementOwnerExtractor.extract(rows, headerRow));
        return names;
    }

    private List<MonthStat> monthStats(List<StatementEntry> entries,
                                       StatementMatcher.MatchResult result) {
        Map<YearMonth, MonthStat> byMonth = new LinkedHashMap<>();
        Set<StatementEntry> matched = identitySet(result.matched);
        Set<StatementEntry> toInsert = identitySet(result.toInsert);
        Set<StatementEntry> alreadyImported = identitySet(result.alreadyImported);
        for (StatementEntry entry : entries) {
            YearMonth month = YearMonth.from(Instant.ofEpochMilli(entry.occurredAt).atZone(zoneId));
            MonthStat stat = byMonth.get(month);
            if (stat == null) {
                stat = new MonthStat();
                stat.month = month;
                byMonth.put(month, stat);
            }
            stat.total++;
            if (matched.contains(entry)) stat.matched++;
            if (toInsert.contains(entry)) stat.toInsert++;
            if (alreadyImported.contains(entry)) stat.alreadyImported++;
        }
        return new ArrayList<>(byMonth.values());
    }

    private static Set<StatementEntry> identitySet(List<StatementEntry> entries) {
        Set<StatementEntry> set = Collections.newSetFromMap(new IdentityHashMap<>());
        set.addAll(entries);
        return set;
    }

    /** Returns the number of rows actually inserted (unique fingerprint conflicts are ignored). */
    public int commit(Preview preview) {
        if (preview == null) return 0;
        final int[] inserted = {0};
        final boolean[] dataChanged = {false};
        app.getDatabase().runInTransaction(() -> {
            for (StatementEntry entry : preview.result.toInsert) {
                MoneyTransaction transaction = new MoneyTransaction();
                transaction.amount = entry.amount;
                transaction.type = entry.type;
                transaction.occurredAt = entry.occurredAt;
                transaction.sourcePackage = "statement." + preview.bankKey;
                transaction.sourceName = "Sao kê " + StatementBanks.label(preview.bankKey);
                transaction.rawNotification = nullToEmpty(entry.description);
                transaction.parser = "statement";
                transaction.fingerprint = StatementMatcher.fingerprint(preview.bankKey, entry);
                transaction.note = nullToEmpty(entry.counterparty);
                transaction.category = "Chưa phân loại";
                if (preview.internalPlan.isInternal(entry)) {
                    transaction.internalTransfer = true;
                    transaction.accountFrom = InternalTransferDetector.accountFrom(
                        entry, preview.bankKey);
                    transaction.accountTo = InternalTransferDetector.accountTo(
                        entry, preview.bankKey);
                }
                if (app.getDatabase().transactionDao().insert(transaction) != -1) {
                    inserted[0]++;
                    dataChanged[0] = true;
                }
            }
            for (InternalTransferPlanner.Update update : preview.internalPlan.updates) {
                MoneyTransaction transaction = update.transaction;
                if (!InternalTransferPlanner.canMark(transaction)) continue;
                transaction.internalTransfer = true;
                if (isEmpty(transaction.accountFrom)) {
                    transaction.accountFrom = nullToEmpty(update.accountFrom);
                }
                if (isEmpty(transaction.accountTo)) {
                    transaction.accountTo = nullToEmpty(update.accountTo);
                }
                // Match TransactionRepository's local-edit contract for Sheets sync.
                transaction.synced = false;
                transaction.localRevision++;
                app.getDatabase().transactionDao().update(transaction);
                dataChanged[0] = true;
            }
        });
        app.getSettingsStore().saveOwnerNames(joinOwnerNames(preview.ownerNames));
        app.getRepository().rebuildModelV2();
        if (dataChanged[0]) SyncTrigger.onLocalChange(app);
        return inserted[0];
    }

    private static String joinOwnerNames(Set<String> ownerNames) {
        StringBuilder value = new StringBuilder();
        for (String name : ownerNames) {
            String normalized = TextNorm.norm(name);
            if (normalized.isEmpty()) continue;
            if (value.length() > 0) value.append('|');
            value.append(normalized);
        }
        return value.toString();
    }

    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private List<List<String>> readRows(InputStream input, String fileName, String mime)
            throws IOException {
        String extension = extension(fileName);
        String safeMime = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if ("csv".equals(extension) || safeMime.startsWith("text/") || safeMime.contains("csv")) {
            return new CsvReader().read(input);
        }
        if ("xlsx".equals(extension) || safeMime.equals(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) {
            return new XlsxReader().read(input);
        }

        BufferedInputStream buffered = new BufferedInputStream(input);
        buffered.mark(4);
        int first = buffered.read();
        int second = buffered.read();
        buffered.reset();
        return first == 'P' && second == 'K'
            ? new XlsxReader().read(buffered) : new CsvReader().read(buffered);
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = app.getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) return cursor.getString(index);
            }
        } catch (Exception ignored) {
            // Some document providers do not support metadata queries.
        }
        return uri.getLastPathSegment();
    }

    private static String extension(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        return dot < 0 || dot == fileName.length() - 1
            ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String normalizeBank(String bankKey) {
        if (bankKey == null) return "other";
        switch (bankKey) {
            case "mb":
            case "bidv":
            case "vcb":
            case "tcb":
            case "vietinbank":
            case "tpbank":
            case "acb":
            case "other":
                return bankKey;
            default:
                return "other";
        }
    }

    public static class MonthStat {
        public YearMonth month;
        public int total;
        public int matched;
        public int toInsert;
        public int alreadyImported;
    }

    public static class Preview {
        public final String bankKey;
        public final StatementLayout layout;
        public final List<StatementEntry> entries;
        public final StatementMatcher.MatchResult result;
        public final List<MonthStat> months;
        public final long fromMillis;
        public final long toMillis;
        public final boolean usedAi;
        public final int internalNew;
        public final int internalMarks;
        final Set<String> ownerNames;
        final InternalTransferPlanner.Plan internalPlan;

        Preview(String bankKey, StatementLayout layout, List<StatementEntry> entries,
                StatementMatcher.MatchResult result, List<MonthStat> months,
                long fromMillis, long toMillis, boolean usedAi, Set<String> ownerNames,
                InternalTransferPlanner.Plan internalPlan) {
            this.bankKey = bankKey;
            this.layout = layout;
            this.entries = entries;
            this.result = result;
            this.months = months;
            this.fromMillis = fromMillis;
            this.toMillis = toMillis;
            this.usedAi = usedAi;
            this.ownerNames = Collections.unmodifiableSet(new LinkedHashSet<>(ownerNames));
            this.internalPlan = internalPlan;
            int newInternal = 0;
            for (StatementEntry entry : result.toInsert) {
                if (internalPlan.isInternal(entry)) newInternal++;
            }
            this.internalNew = newInternal;
            this.internalMarks = internalPlan.updates.size();
        }

        public boolean isInternal(StatementEntry entry) {
            return internalPlan.isInternal(entry);
        }
    }
}
