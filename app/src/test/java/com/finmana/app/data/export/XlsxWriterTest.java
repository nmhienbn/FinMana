package com.finmana.app.data.export;

import com.finmana.app.data.importer.XlsxReader;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class XlsxWriterTest {
    @Test
    public void writesRequiredArchiveMetadataAndStyles() throws Exception {
        byte[] bytes = workbook();
        Map<String, String> entries = entries(bytes);
        assertTrue(entries.keySet().containsAll(Arrays.asList(
            "[Content_Types].xml", "_rels/.rels", "xl/workbook.xml",
            "xl/_rels/workbook.xml.rels", "xl/worksheets/sheet1.xml", "xl/styles.xml")));
        assertFalse(entries.containsKey("xl/sharedStrings.xml"));

        String workbook = entries.get("xl/workbook.xml");
        assertTrue(workbook.contains("name=\"Giao dịch &amp; Thu\""));
        assertTrue(entries.get("xl/_rels/workbook.xml.rels")
            .contains("Target=\"worksheets/sheet1.xml\""));
        assertTrue(entries.get("xl/styles.xml").contains("formatCode=\"#,##0\""));
        String sheet = entries.get("xl/worksheets/sheet1.xml");
        assertTrue(sheet.contains("<c r=\"A1\" s=\"1\" t=\"inlineStr\">"));
        assertTrue(sheet.contains("<c r=\"D2\" s=\"2\"><v>123456</v></c>"));
        assertTrue(sheet.contains("<c r=\"J2\" s=\"2\"><v>2000</v></c>"));
        assertTrue(sheet.contains("state=\"frozen\""));
        assertTrue(sheet.contains("ref=\"A1:N2\""));
    }

    @Test
    public void existingReaderReadsVietnameseNumbersAndEscapedInlineText() throws Exception {
        List<List<String>> rows = new XlsxReader().read(new ByteArrayInputStream(workbook()));

        assertEquals(2, rows.size());
        assertEquals(Arrays.asList("Ngày", "Giờ", "Loại", "Số tiền", "Danh mục", "Ghi chú",
            "Nguồn", "Khoản", "Đối tác", "Chi hộ", "Từ", "Đến", "Gốc", "Mã"), rows.get(0));
        List<String> data = rows.get(1);
        assertEquals(14, data.size());
        assertEquals("Bảo Ngọc", data.get(0));
        assertEquals("123456", data.get(3));
        assertEquals("Ăn uống", data.get(4));
        assertEquals("<bữa> & \"ngon\" 'thật'", data.get(5));
        assertEquals("2000", data.get(9));
        assertEquals("NGUYEN VAN A", data.get(8));
    }

    private static byte[] workbook() throws Exception {
        List<List<?>> rows = new ArrayList<>();
        rows.add(Arrays.asList("Ngày", "Giờ", "Loại", "Số tiền", "Danh mục", "Ghi chú",
            "Nguồn", "Khoản", "Đối tác", "Chi hộ", "Từ", "Đến", "Gốc", "Mã"));
        rows.add(Arrays.asList("Bảo Ngọc", "11:05", "Chi", 123_456L, "Ăn uống",
            "<bữa> & \"ngon\" 'thật'\u0001", "Ví", "Chi thường", "NGUYEN VAN A", 2_000L,
            "Tiền mặt", "Ngân hàng", "Khoản gốc", "sync-1"));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        XlsxWriter.write(output, rows, "Giao dịch & Thu");
        return output.toByteArray();
    }

    private static Map<String, String> entries(byte[] bytes) throws Exception {
        Map<String, String> result = new HashMap<>();
        ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes));
        ZipEntry entry;
        byte[] buffer = new byte[1024];
        while ((entry = zip.getNextEntry()) != null) {
            ByteArrayOutputStream content = new ByteArrayOutputStream();
            int count;
            while ((count = zip.read(buffer)) != -1) content.write(buffer, 0, count);
            result.put(entry.getName(), content.toString(StandardCharsets.UTF_8.name()));
        }
        return result;
    }
}
