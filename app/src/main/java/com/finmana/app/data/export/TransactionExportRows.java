package com.finmana.app.data.export;

import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.TransactionKind;
import com.finmana.app.data.TransactionKindMapper;
import com.finmana.app.data.TransactionType;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Builds the locale-independent values used by both CSV and XLSX transaction exports. */
public final class TransactionExportRows {
    public static final int COLUMN_COUNT = 14;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** Android-facing text hooks; all returned values may safely be rendered as cell text. */
    public interface Labels {
        String category(String rawCategory);
        String source(String rawSource);
        String type(TransactionType type);

        /** For ORDINARY, type distinguishes ordinary income from ordinary expense. */
        String kind(TransactionKind kind, TransactionType type);
    }

    private TransactionExportRows() {}

    /**
     * Returns the header and export rows. The range is inclusive at from and exclusive at to.
     * Split parents with active parts are represented only by their in-range active parts.
     */
    public static List<List<Object>> build(List<MoneyTransaction> all, List<String> headers,
                                           long from, long to, ZoneId zone, Labels labels) {
        if (headers == null || headers.size() != COLUMN_COUNT) {
            throw new IllegalArgumentException("Exactly 14 export headers are required");
        }
        if (zone == null) throw new IllegalArgumentException("zone == null");
        if (labels == null) throw new IllegalArgumentException("labels == null");

        List<List<Object>> result = new ArrayList<>();
        List<Object> header = new ArrayList<>(COLUMN_COUNT);
        for (String value : headers) header.add(text(value));
        result.add(header);

        List<MoneyTransaction> topLevel = SplitSupport.topLevel(all);
        topLevel.sort(Comparator.comparingLong((MoneyTransaction tx) -> tx.occurredAt)
            .thenComparingLong(tx -> tx.id));
        Map<String, List<MoneyTransaction>> partsByParent = SplitSupport.partsByParent(all);
        for (MoneyTransaction parent : topLevel) {
            if (!inRange(parent.occurredAt, from, to)) continue;
            List<MoneyTransaction> parts = partsByParent.get(parent.syncId);
            if (parts != null && !parts.isEmpty()) {
                for (MoneyTransaction part : parts) {
                    if (inRange(part.occurredAt, from, to)) {
                        result.add(row(part, parentReference(parent), zone, labels));
                    }
                }
            } else {
                result.add(row(parent, "", zone, labels));
            }
        }
        return result;
    }

    private static List<Object> row(MoneyTransaction transaction, String parentReference,
                                    ZoneId zone, Labels labels) {
        Instant instant = Instant.ofEpochMilli(transaction.occurredAt);
        List<Object> row = new ArrayList<>(COLUMN_COUNT);
        row.add(DATE.format(instant.atZone(zone)));
        row.add(TIME.format(instant.atZone(zone)));
        row.add(text(transaction.type == null ? "" : labels.type(transaction.type)));
        row.add(Math.abs(transaction.amount));
        row.add(text(labels.category(transaction.category)));
        row.add(text(transaction.note));
        row.add(text(labels.source(transaction.sourceName)));
        TransactionKind kind = TransactionKindMapper.fromTransaction(transaction);
        row.add(text(labels.kind(kind, transaction.type)));
        row.add(text(transaction.debtParty));
        row.add(transaction.advancedAmount == 0 ? "" : Math.abs(transaction.advancedAmount));
        row.add(text(transaction.accountFrom));
        row.add(text(transaction.accountTo));
        row.add(text(parentReference));
        row.add(text(transaction.syncId));
        return row;
    }

    private static String parentReference(MoneyTransaction parent) {
        return parent.note == null || parent.note.trim().isEmpty()
            ? text(parent.syncId) : parent.note;
    }

    private static boolean inRange(long occurredAt, long from, long to) {
        return occurredAt >= from && occurredAt < to;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
