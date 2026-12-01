package com.finmana.app.data.importer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class TextNormTest {
    @Test
    public void stripsVietnameseDiacriticsMarkersAndWhitespace() {
        assertEquals("ngay giao dich d d",
            TextNorm.norm("  NGÀY\r\n GIAO_x000D_ DỊCH đ Đ  "));
        assertEquals("", TextNorm.norm(null));
    }
}
