package com.finmana.app.data.export;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class CsvExporterTest {
    @Test
    public void writesBomDigitsNullsAndRfc4180Quoting() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        CsvExporter.write(output, Arrays.asList(
            Arrays.asList("Name", "Note", 12_345L, null),
            Arrays.asList("NGUYEN VAN A", "comma, quote \" and\nnewline", -250L, "plain"),
            null));

        byte[] bytes = output.toByteArray();
        assertArrayEquals(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF},
            Arrays.copyOf(bytes, 3));
        String csv = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        assertEquals("Name,Note,12345,\r\n"
            + "NGUYEN VAN A,\"comma, quote \"\" and\nnewline\",-250,plain\r\n\r\n", csv);
    }

    @Test
    public void vietnameseAndEmbeddedNewlineRoundTripAsUtf8() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        CsvExporter.write(output, Collections.singletonList(
            Arrays.asList("Bảo Ngọc", "Cà phê sáng\năn nhẹ", 45_000L)));

        String csv = output.toString(StandardCharsets.UTF_8.name());
        assertEquals("\uFEFFBảo Ngọc,\"Cà phê sáng\năn nhẹ\",45000\r\n", csv);
    }
}
