package com.finmana.app;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class CounterpartyExtractorTest {
    @Test
    public void extractsMbRecipientAndStopsBeforeTraceCode() {
        String raw = "Thông báo biến động số dư\n"
            + "TK 01xxx111|GD: -40,000VND 01/11/26 11:23 |SD: 1,000,000VND|"
            + "DEN: PHAM VAN NAM - -MS00T0000000001|"
            + "ND: NGUYEN VAN A chuyen tien - Ma giao dich/ Trace 000001";
        assertEquals("Pham Van Nam", CounterpartyExtractor.extract(raw));
    }

    @Test
    public void extractsMbRecipientBeforeAccountNumber() {
        String raw = "Thông báo biến động số dư\n"
            + "TK 01xxx111|GD: -163,000VND 12/07/26 11:22 |SD: 2,000,000VND|"
            + "DEN: LE THI MAI - 100000000001|ND: NGUYEN VAN A chuyen tien";
        assertEquals("Le Thi Mai", CounterpartyExtractor.extract(raw));
    }

    @Test
    public void rejectsPosIdentifierInsteadOfTreatingItAsAName() {
        String raw = "Thông báo biến động số dư\n"
            + "TK 01xxx111|GD: -41,000VND 13/07/26 08:14 |SD: 3,000,000VND|"
            + "DEN: -600000000001|ND: POSRETAIL-600000000001-41000-VND-"
            + "AUTHCODE-000001-TID-99999999-MID-000000000000001-TRXCODE-";
        assertNull(CounterpartyExtractor.extract(raw));
    }

    @Test
    public void extractsBidvMerchantBeforeBankName() {
        String raw = "Thông báo BIDV\nTh\u1eddi gian giao dịch: 11:05 01/11/2026\n"
            + "Tài khoản thanh toán: 1234567890\nSố tiền GD: -5,000 VND\n"
            + "Số dư cuối: 4,000,000 VND\n"
            + "Nội dung giao dịch: MB-TKThe M99900000000001_BAO TANG HA NOI, tai Techcombank. "
            + "ND NGUYEN VAN A Chuyen tien -CTLNHIDO000000000000001\n"
            + "Mã giao dịch: 0000AbCd-0000000";
        assertEquals("Bao Tang Ha Noi", CounterpartyExtractor.extract(raw));
    }

    @Test
    public void extractsShortBidvAccountFee() {
        String raw = "Thông báo BIDV\n...Nội dung giao dịch: THU PHI QLTK T06/2026 "
            + "TK 1234567890\n...";
        assertEquals("Thu Phi Qltk T06/2026", CounterpartyExtractor.extract(raw));
    }

    @Test
    public void handlesMissingAndTuPatterns() {
        assertNull(CounterpartyExtractor.extract(null));
        assertEquals("Nguyen Van An", CounterpartyExtractor.extract("Chuyen khoan tu NGUYEN VAN AN - GD 123"));
    }
}
