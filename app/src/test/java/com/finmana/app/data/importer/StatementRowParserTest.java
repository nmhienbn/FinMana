package com.finmana.app.data.importer;

import com.finmana.app.data.TransactionType;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class StatementRowParserTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Test
    public void parsesAmountConventionsAndFallbackReferences() {
        StatementLayout layout = amountLayout();
        List<List<String>> rows = Arrays.asList(
            Arrays.asList("01/02/2026", "40,000", "Một_x000D_ hai"),
            Arrays.asList("02/02/2026 03:04", "40.000", "Hai"),
            Arrays.asList("03-02-2026 03:04:05", "40000", "Ba"),
            Arrays.asList("2026-02-04", "40000.0", "Bốn"),
            Arrays.asList("2026-02-05 03:04:05", "1.234.567,00", "Năm"),
            Arrays.asList("06/02/2026", "(1,000)", "Sáu"),
            Arrays.asList("07/02/2026", "-5000", "Bảy"),
            Arrays.asList("08/02/2026", "0", "Không")
        );

        List<StatementEntry> entries = StatementRowParser.parse(rows, layout, ZONE);
        assertEquals(7, entries.size());
        long[] expected = {40_000, 40_000, 40_000, 40_000, 1_234_567, 1_000, 5_000};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], entries.get(i).amount);
            assertEquals(16, entries.get(i).reference.length());
            assertEquals("", entries.get(i).counterparty);
            assertEquals("", entries.get(i).counterpartyBank);
        }
        assertEquals("Một hai", entries.get(0).description);
        assertEquals(TransactionType.EXPENSE, entries.get(5).type);
        assertEquals(TransactionType.EXPENSE, entries.get(6).type);
        assertFalse(entries.get(0).reference.equals(entries.get(1).reference));
    }

    @Test
    public void parsesExcelSerialInSuppliedZone() {
        StatementLayout layout = amountLayout();
        List<StatementEntry> entries = StatementRowParser.parse(Arrays.asList(
            Arrays.asList("40000.5", "40000", "Excel")), layout, ZONE);

        assertEquals(1, entries.size());
        long expected = LocalDate.of(2009, 7, 6).atTime(12, 0).atZone(ZONE)
            .toInstant().toEpochMilli();
        assertEquals(expected, entries.get(0).occurredAt);
    }

    @Test
    public void genuineDecimalAmountsRoundInsteadOfScalingVnd() {
        StatementLayout layout = amountLayout();
        List<StatementEntry> entries = StatementRowParser.parse(Arrays.asList(
            Arrays.asList("01/02/2026", "1.5", "Lẻ"),
            Arrays.asList("02/02/2026", "1,49", "Lẻ")), layout, ZONE);

        assertEquals(2L, entries.get(0).amount);
        assertEquals(1L, entries.get(1).amount);
    }

    private static StatementLayout amountLayout() {
        StatementLayout layout = new StatementLayout();
        layout.headerRow = 0;
        layout.dataStartRow = 0;
        layout.dateCol = 0;
        layout.amountCol = 1;
        layout.descriptionCol = 2;
        layout.bankKey = "other";
        return layout;
    }
}
