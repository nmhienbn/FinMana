package com.finmana.app.google;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionType;

import org.junit.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class GoogleSheetsUtilsTest {
    private static final String ZONE = "Asia/Ho_Chi_Minh";

    @Test
    public void dateSerialUsesSheetsEpochAndSpreadsheetZone() {
        long localMidnight = ZonedDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneId.of(ZONE))
            .toInstant().toEpochMilli();
        assertEquals(46023d, GoogleSheetsUtils.millisToDateSerial(localMidnight, ZONE), 0.000000001);
        assertEquals(localMidnight, GoogleSheetsUtils.dateSerialToMillis(46023d, ZONE));

        long timestamp = LocalDateTime.of(2026, 9, 15, 12, 34, 56)
            .atZone(ZoneId.of(ZONE)).toInstant().toEpochMilli();
        double serial = GoogleSheetsUtils.millisToDateSerial(timestamp, ZONE);
        assertEquals(timestamp, GoogleSheetsUtils.dateSerialToMillis(serial, ZONE));
        assertEquals(timestamp, GoogleSheetsUtils.numberAsDateMillis(Double.valueOf(serial), ZONE).longValue());
        assertNull(GoogleSheetsUtils.numberAsDateMillis("15/09/2026 12:34:56", ZONE));
    }

    @Test
    public void cellDataRowBuilderTypesAllSeventeenColumns() {
        long timestamp = LocalDateTime.of(2026, 6, 1, 7, 8, 9)
            .atZone(ZoneId.of(ZONE)).toInstant().toEpochMilli();
        MoneyTransaction tx = new MoneyTransaction();
        tx.occurredAt = timestamp;
        tx.type = TransactionType.EXPENSE;
        tx.amount = 125000;
        tx.category = "Ăn uống";
        tx.note = "Cà phê";
        tx.sourceName = "Thủ công";
        tx.parser = "manual";
        tx.sourcePackage = "manual";
        tx.rawNotification = "";
        tx.syncId = "sync-123";
        tx.advancedAmount = 25000;
        tx.debtParty = "An";
        tx.internalTransfer = false;

        List<GoogleSheetsUtils.CellValue> row = GoogleSheetsUtils.buildCellDataRow(tx, ZONE);
        assertEquals(17, row.size());
        assertTrue(row.get(0).number);
        assertEquals(timestamp, GoogleSheetsUtils.dateSerialToMillis(row.get(0).numberValue, ZONE));
        assertEquals("EXPENSE", row.get(1).stringValue);
        assertTrue(row.get(2).number);
        assertEquals(125000d, row.get(2).numberValue, 0d);
        assertEquals("Ăn uống", row.get(3).stringValue);
        assertEquals("sync-123", row.get(9).stringValue);
        assertTrue(row.get(10).number);
        assertEquals(25000d, row.get(10).numberValue, 0d);
        assertEquals("An", row.get(11).stringValue);
        assertEquals("", row.get(13).stringValue);
        assertEquals("Ứng hộ / chia bill", row.get(16).stringValue);
        assertFalse(row.get(9).number);
    }

    @Test
    public void parsesUnformattedNumbersAndLegacyStringsWithoutLosingPrecisionOrder() {
        assertEquals(Long.valueOf(12346), GoogleSheetsUtils.parseVndAmount(Double.valueOf(12345.6)));
        assertEquals(Long.valueOf(125000), GoogleSheetsUtils.parseVndAmount("125000"));
        assertEquals(Long.valueOf(100000), GoogleSheetsUtils.parseVndAmount("100.000 ₫"));
        assertEquals(Long.valueOf(1235), GoogleSheetsUtils.parseVndAmount("1.234,56 ₫"));
        assertEquals(Long.valueOf(1235), GoogleSheetsUtils.parseVndAmount("1,234.56 VND"));
        assertEquals(Long.valueOf(1234), GoogleSheetsUtils.parseVndAmount("1,234"));
        assertNull(GoogleSheetsUtils.parseVndAmount("không có số"));
        assertNull(GoogleSheetsUtils.parseVndAmount(null));
    }

    @Test
    public void emptyRowDetectionReturnsOnlyInternalCompletelyEmptyBlocks() {
        List<List<?>> rows = new ArrayList<>();
        rows.add(Arrays.asList("Thờigian", "Loại", "Số tiền"));
        rows.add(Collections.emptyList());
        rows.add(Arrays.asList("", null, ""));
        rows.add(Arrays.asList("46023", "EXPENSE", "1000"));
        rows.add(Arrays.asList("", "", ""));
        rows.add(Arrays.asList("46024", "INCOME", "2000"));
        rows.add(Collections.emptyList()); // trailing rows are removed by shrinking the table range

        List<GoogleSheetsUtils.RowBlock> blocks =
            GoogleSheetsUtils.findInternalEmptyRowBlocks(rows, 3);
        assertEquals(2, blocks.size());
        assertEquals(1, blocks.get(0).startIndex);
        assertEquals(3, blocks.get(0).endIndex);
        assertEquals(4, blocks.get(1).startIndex);
        assertEquals(5, blocks.get(1).endIndex);
    }

    @Test
    public void emptyRowDetectionRequiresEveryColumnToBeEmpty() {
        List<List<?>> rows = Arrays.asList(
            Arrays.asList("header", "", ""),
            Arrays.asList("", "", "value-in-Q"),
            Arrays.asList("last", "", "")
        );
        assertTrue(GoogleSheetsUtils.findInternalEmptyRowBlocks(rows, 3).isEmpty());
    }
}
