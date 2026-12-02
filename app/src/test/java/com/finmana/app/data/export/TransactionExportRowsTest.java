package com.finmana.app.data.export;

import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionKind;
import com.finmana.app.data.TransactionType;

import org.junit.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class TransactionExportRowsTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final List<String> HEADERS = Arrays.asList(
        "Ngày", "Giờ", "Loại", "Số tiền", "Danh mục", "Ghi chú", "Nguồn", "Khoản",
        "Đối tác", "Chi hộ", "Từ", "Đến", "Gốc", "Mã");

    @Test
    public void activePartsReplaceParentAndNoPartsParentIsExported() {
        MoneyTransaction parent = transaction("parent", 999_999, 2_000);
        parent.note = "Bữa tối chung";
        parent.splitTotal = 100_000;
        MoneyTransaction second = part(parent, "part-2", 2, 60_000, 2_001);
        MoneyTransaction first = part(parent, "part-1", 1, 40_000, 2_000);
        first.advancedAmount = -5_000;
        MoneyTransaction deletedPart = part(parent, "deleted-part", 0, 20_000, 2_000);
        deletedPart.deleted = true;
        MoneyTransaction outsidePart = part(parent, "outside-part", 3, 10_000, 3_000);
        MoneyTransaction noParts = transaction("no-parts", 25_000, 1_000);
        noParts.splitTotal = 25_000;
        MoneyTransaction deleted = transaction("deleted", 80_000, 1_500);
        deleted.deleted = true;
        MoneyTransaction boundary = transaction("boundary", 70_000, 3_000);
        List<MoneyTransaction> all = Arrays.asList(second, parent, noParts, deletedPart, first,
            deleted, boundary, outsidePart);
        for (MoneyTransaction transaction : all) {
            transaction.rawNotification = "Sensitive fake phone 0900000000";
        }

        List<List<Object>> rows = TransactionExportRows.build(
            all, HEADERS, 1_000, 3_000, ZONE, new TestLabels());

        assertEquals(4, rows.size());
        assertEquals("no-parts", rows.get(1).get(13));
        assertEquals(25_000L, rows.get(1).get(3));
        assertEquals("", rows.get(1).get(12));
        assertEquals("part-1", rows.get(2).get(13));
        assertEquals(40_000L, rows.get(2).get(3));
        assertEquals(5_000L, rows.get(2).get(9));
        assertEquals("Bữa tối chung", rows.get(2).get(12));
        assertEquals("part-2", rows.get(3).get(13));
        assertEquals(60_000L, rows.get(3).get(3));
        for (List<Object> row : rows) {
            assertEquals(14, row.size());
            for (Object value : row) {
                assertTrue(value instanceof String || value instanceof Long);
                if (value instanceof String) {
                    assertFalse(((String) value).contains("0900000000"));
                    assertFalse(((String) value).contains("Sensitive"));
                }
            }
        }
    }

    @Test
    public void deletedPartsLeaveNoActivePartsSoParentAndItsReferenceFallbackAreUsed() {
        MoneyTransaction parent = transaction("parent-sync", 90_000, 2_000);
        parent.note = "  ";
        parent.splitTotal = 90_000;
        MoneyTransaction deleted = part(parent, "deleted-part", 1, 90_000, 2_000);
        deleted.deleted = true;
        assertEquals("parent-sync", TransactionExportRows.build(
            Arrays.asList(parent, deleted), HEADERS, Long.MIN_VALUE, Long.MAX_VALUE,
            ZONE, new TestLabels()).get(1).get(13));

        deleted.deleted = false;
        List<Object> partRow = TransactionExportRows.build(
            Arrays.asList(parent, deleted), HEADERS, Long.MIN_VALUE, Long.MAX_VALUE,
            ZONE, new TestLabels()).get(1);
        assertEquals("deleted-part", partRow.get(13));
        assertEquals("parent-sync", partRow.get(12));
    }

    @Test
    public void rangeIsInclusiveAtFromExclusiveAtToAndFormatsInSuppliedZone() {
        MoneyTransaction before = transaction("before", 1, 999);
        MoneyTransaction start = transaction("start", -2, 1_000);
        MoneyTransaction end = transaction("end", 3, 2_000);
        List<List<Object>> rows = TransactionExportRows.build(
            Arrays.asList(end, start, before), HEADERS, 1_000, 2_000, ZONE, new TestLabels());
        assertEquals(2, rows.size());
        assertEquals("start", rows.get(1).get(13));
        assertEquals(2L, rows.get(1).get(3));

        start.occurredAt = Instant.parse("2026-02-03T04:05:00Z").toEpochMilli();
        List<Object> dated = TransactionExportRows.build(Collections.singletonList(start), HEADERS,
            Long.MIN_VALUE, Long.MAX_VALUE, ZONE, new TestLabels()).get(1);
        assertEquals("03/02/2026", dated.get(0));
        assertEquals("11:05", dated.get(1));
    }

    @Test
    public void labelsReceiveMapperKindAndTypeForOrdinaryRows() {
        MoneyTransaction income = transaction("income", 10, 1);
        income.type = TransactionType.INCOME;
        MoneyTransaction expense = transaction("expense", 20, 2);
        MoneyTransaction repayment = transaction("repayment", 30, 3);
        repayment.reimbursementForSyncId = "old-debt";
        MoneyTransaction transfer = transaction("transfer", 40, 4);
        transfer.internalTransfer = true;
        transfer.category = "Chuyển khoản";
        transfer.sourceName = "Ngân hàng";

        List<List<Object>> rows = TransactionExportRows.build(
            Arrays.asList(transfer, repayment, expense, income), HEADERS,
            Long.MIN_VALUE, Long.MAX_VALUE, ZONE, new TestLabels());

        assertEquals("local-income", rows.get(1).get(2));
        assertEquals("ordinary-INCOME", rows.get(1).get(7));
        assertEquals("local-expense", rows.get(2).get(2));
        assertEquals("ordinary-EXPENSE", rows.get(2).get(7));
        assertEquals("kind-REPAYMENT", rows.get(3).get(7));
        assertEquals("kind-INTERNAL_TRANSFER", rows.get(4).get(7));
        assertEquals("category-Chuyển khoản", rows.get(4).get(4));
        assertEquals("source-Ngân hàng", rows.get(4).get(6));
    }

    @Test
    public void requiresExactlyFourteenHeaders() {
        try {
            TransactionExportRows.build(new ArrayList<>(), HEADERS.subList(0, 13),
                0, 1, ZONE, new TestLabels());
            fail("Expected header count validation");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("14"));
        }
    }

    private static MoneyTransaction transaction(String syncId, long amount, long occurredAt) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.syncId = syncId;
        transaction.id = occurredAt;
        transaction.amount = amount;
        transaction.occurredAt = occurredAt;
        transaction.type = TransactionType.EXPENSE;
        transaction.category = "Ăn uống";
        transaction.note = "Ghi chú " + syncId;
        transaction.sourceName = "Ví";
        return transaction;
    }

    private static MoneyTransaction part(MoneyTransaction parent, String syncId, int position,
                                         long amount, long occurredAt) {
        MoneyTransaction part = transaction(syncId, amount, occurredAt);
        part.parentSyncId = parent.syncId;
        part.splitPosition = position;
        part.note = "Phần " + position;
        return part;
    }

    private static final class TestLabels implements TransactionExportRows.Labels {
        @Override public String category(String rawCategory) { return "category-" + rawCategory; }
        @Override public String source(String rawSource) { return "source-" + rawSource; }
        @Override public String type(TransactionType type) {
            return type == TransactionType.INCOME ? "local-income" : "local-expense";
        }
        @Override public String kind(TransactionKind kind, TransactionType type) {
            return kind == TransactionKind.ORDINARY ? "ordinary-" + type : "kind-" + kind;
        }
    }
}
