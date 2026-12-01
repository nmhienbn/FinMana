package com.finmana.app.data.importer;

import com.finmana.app.data.TransactionType;

import org.junit.Test;

import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class StatementLayoutDetectorTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Test
    public void detectsMbBilingualHeaderUsingKeywordPriorities() {
        List<List<String>> rows = Arrays.asList(
            Arrays.asList("MB BANK - NGÂN HÀNG QUÂN ĐỘI", "0000000000"),
            Arrays.asList("SỐ DƯ ĐẦU KỲ", "1.000"),
            Arrays.asList("NGÀY GIAO DỊCH", "NGÀY HẠCH TOÁN", "PHÁT SINH NỢ",
                "PHÁT SINH CÓ", "DIỄN GIẢI", "MÃ GIAO DỊCH", "SỐ THAM CHIẾU",
                "TÊN ĐỐI ỨNG"),
            Arrays.asList("TRANS.DATE", "POSTING DATE", "DEBIT", "CREDIT",
                "DESCRIPTION", "TRANSACTION NO", "REFERENCE", "CORRESPONDENT NAME"),
            Arrays.asList("02/01/2026 08:09:10", "02/01/2026", "40.000", "0",
                "Chuyển_x000D_ tiền", "IGNORED", "MB-REF", "NGUYEN VAN A"),
            Arrays.asList("03/01/2026 10:11", "03/01/2026", "0", "1.234.567,00",
                "Nhận tiền", "IGNORED-2", "MB-REF-2", "NGUYEN VAN A"),
            Arrays.asList("TỔNG CỘNG", "", "40.000", "1.234.567,00"),
            Arrays.asList("04/01/2026", "04/01/2026", "99.000", "0", "Sau tổng")
        );

        StatementLayout layout = StatementLayoutDetector.detect(rows, "sao-ke.xlsx");
        assertEquals(2, layout.headerRow);
        assertEquals(3, layout.dataStartRow);
        assertEquals(0, layout.dateCol);
        assertEquals(2, layout.debitCol);
        assertEquals(3, layout.creditCol);
        assertEquals(4, layout.descriptionCol);
        assertEquals(6, layout.referenceCol);
        assertEquals(7, layout.counterpartyCol);
        assertEquals("mb", layout.bankKey);
        assertEquals("MB Bank", StatementBanks.label(layout.bankKey));
        assertEquals("com.mbmobile", StatementBanks.notificationPackage(layout.bankKey));

        List<StatementEntry> entries = StatementRowParser.parse(rows, layout, ZONE);
        assertEquals(2, entries.size());
        assertEquals(TransactionType.EXPENSE, entries.get(0).type);
        assertEquals(40_000L, entries.get(0).amount);
        assertEquals("Chuyển tiền", entries.get(0).description);
        assertEquals("NGUYEN VAN A", entries.get(0).counterparty);
        assertEquals("MB-REF", entries.get(0).reference);
        assertEquals(TransactionType.INCOME, entries.get(1).type);
        assertEquals(1_234_567L, entries.get(1).amount);
    }

    @Test
    public void detectsBidvAmountHeaderAndStopsAtBilingualTotal() {
        List<List<String>> rows = Arrays.asList(
            Arrays.asList("BIDV - NGÂN HÀNG ĐẦU TƯ VÀ PHÁT TRIỂN", "0000000000"),
            Arrays.asList("NGÀY GIAO DỊCH", "SỐ TIỀN", "MÔ TẢ", "SỐ THAM CHIẾU",
                "NGƯỜI NHẬN"),
            Arrays.asList("TRANSACTION DATE", "AMOUNT", "DESCRIPTION", "REFERENCE",
                "BENEFICIARY"),
            Arrays.asList("OPENING BALANCE", "40,000"),
            Arrays.asList("05-01-2026 12:13:14", "40000.0", "Nhận", "BIDV-1",
                "NGUYEN VAN A"),
            Arrays.asList("2026-01-06 12:13:14", "-5000", "Chi", "BIDV-2",
                "NGUYEN VAN A"),
            Arrays.asList("CLOSING BALANCE", "35,000"),
            Arrays.asList("2026-01-07", "40000", "Sau tổng", "BIDV-3", "NGUYEN VAN A")
        );

        StatementLayout layout = StatementLayoutDetector.detect(rows, "bidv-statement.csv");
        assertEquals(1, layout.headerRow);
        assertEquals(2, layout.dataStartRow);
        assertEquals(0, layout.dateCol);
        assertEquals(1, layout.amountCol);
        assertEquals(-1, layout.debitCol);
        assertEquals(-1, layout.creditCol);
        assertEquals("bidv", layout.bankKey);

        List<StatementEntry> entries = StatementRowParser.parse(rows, layout, ZONE);
        assertEquals(2, entries.size());
        assertEquals(TransactionType.INCOME, entries.get(0).type);
        assertEquals(40_000L, entries.get(0).amount);
        assertEquals(TransactionType.EXPENSE, entries.get(1).type);
        assertEquals(5_000L, entries.get(1).amount);
    }

    @Test
    public void detectsBidvDebitCreditLayoutAndUsesReferenceInsteadOfTypeCode() {
        List<List<String>> rows = Arrays.asList(
            Arrays.asList("NGÂN HÀNG TMCP ĐẦU TƯ VÀ PHÁT TRIỂN VIỆT NAM"),
            Arrays.asList("STT", "Ngày\ngiao dịch", "Ngày\nhiệu lực", "Mã\ngiao dịch",
                "Phát sinh\nnợ", "Phát sinh\ncó", "Số dư", "Số chứng từ", "Mã GDV",
                "Mã CN", "Diễn giải", "Tài khoản đối ứng", "Tên đối ứng",
                "Ngân hàng đối ứng", "Số tham chiếu"),
            Arrays.asList("(No)", "(Trans.Date)", "(EFD.Date)", "(Trans.Code)",
                "(Debit amount)", "(Credit amount)", "(Balance)", "SEQ No.", "Teller ID",
                "Branch", "(Txn. Description)", "Correspondent Account",
                "Correspondent Name", "Correspondent Bank", "(Reference number)"),
            Arrays.asList("Số dư đầu kỳ", "", "", "", "", "", "100000"),
            Arrays.asList("(Opening balance)", "", "", "", "", "", "100000"),
            Arrays.asList("1", "22/01/2026 08:36:10", "22/01/2026", "DD", "0",
                "40000", "140000", "SEQ-1", "GDV", "CN", "Nhận_x000D_ tiền",
                "0000000000", "NGUYEN VAN A", "BANK", "BIDV-REF"),
            Arrays.asList("Tổng phát sinh trong kỳ", "", "", "", "0", "40000")
        );

        StatementLayout layout = StatementLayoutDetector.detect(rows, "statement.xlsx");
        assertEquals(1, layout.headerRow);
        assertEquals(1, layout.dateCol);
        assertEquals(4, layout.debitCol);
        assertEquals(5, layout.creditCol);
        assertEquals(10, layout.descriptionCol);
        assertEquals(12, layout.counterpartyCol);
        assertEquals(13, layout.counterpartyBankCol);
        assertEquals(14, layout.referenceCol);
        assertEquals("bidv", layout.bankKey);

        List<StatementEntry> entries = StatementRowParser.parse(rows, layout, ZONE);
        assertEquals(1, entries.size());
        assertEquals(TransactionType.INCOME, entries.get(0).type);
        assertEquals(40_000L, entries.get(0).amount);
        assertEquals("Nhận tiền", entries.get(0).description);
        assertEquals("BANK", entries.get(0).counterpartyBank);
        assertEquals("BIDV-REF", entries.get(0).reference);
    }

    @Test
    public void detectsOutgoingCounterpartyAndPrefersSpecificBankColumn() {
        List<List<String>> rows = Arrays.asList(
            Arrays.asList("NGÀY GIAO DỊCH", "SỐ TIỀN", "Đơn vị chuyển",
                "Ngân hàng", "Ngân hàng thụ hưởng"),
            Arrays.asList("08/01/2026", "-40000", "NGUYEN VAN A", "MB Bank", "BIDV")
        );

        StatementLayout layout = StatementLayoutDetector.detect(rows, "mb.xlsx");
        assertEquals(2, layout.counterpartyCol);
        assertEquals(4, layout.counterpartyBankCol);
        StatementEntry entry = StatementRowParser.parse(rows, layout, ZONE).get(0);
        assertEquals("NGUYEN VAN A", entry.counterparty);
        assertEquals("BIDV", entry.counterpartyBank);
    }
}
