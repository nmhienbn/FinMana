package com.finmana.app.data.importer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class StatementBanksTest {
    @Test
    public void resolvesKnownBankNamesSwiftCodesAndShortCodes() {
        assertEquals("MB Bank", StatementBanks.labelFromText("MSCBVNVX"));
        assertEquals("MB Bank", StatementBanks.labelFromText("NGÂN HÀNG QUÂN ĐỘI"));
        assertEquals("MB Bank", StatementBanks.labelFromText("MB"));
        assertEquals("BIDV", StatementBanks.labelFromText("BIDVVNVX"));
        assertEquals("BIDV", StatementBanks.labelFromText("Đầu tư và phát triển"));
        assertEquals("Vietcombank", StatementBanks.labelFromText("BFTVVNVX"));
        assertEquals("Vietcombank", StatementBanks.labelFromText("VCB Hà Nội"));
        assertEquals("Techcombank", StatementBanks.labelFromText("TCB"));
        assertEquals("VietinBank", StatementBanks.labelFromText("ICBVVNVX"));
        assertEquals("TPBank", StatementBanks.labelFromText("Tiên Phong"));
        assertEquals("ACB", StatementBanks.labelFromText("ASCKVNVX"));
        assertEquals("MoMo", StatementBanks.labelFromText("Ví MoMo"));
        assertEquals("VPBank", StatementBanks.labelFromText("VPBank"));
    }

    @Test
    public void unknownBankHasNoDisplayLabel() {
        assertEquals("", StatementBanks.labelFromText("Ngân hàng chưa biết"));
        assertEquals("", StatementBanks.labelFromText(null));
    }
}
