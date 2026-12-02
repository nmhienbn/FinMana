package com.finmana.app.data.export;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Writes RFC 4180 comma-separated values without locale-specific number formatting. */
public final class CsvExporter {
    private CsvExporter() {}

    /** Writes a UTF-8 BOM and a CRLF-terminated record for every supplied row. */
    public static void write(OutputStream output, List<? extends List<?>> rows)
            throws IOException {
        if (output == null) throw new IllegalArgumentException("output == null");
        Writer writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
        writer.write('\uFEFF');
        if (rows != null) {
            for (List<?> row : rows) {
                if (row != null) {
                    for (int column = 0; column < row.size(); column++) {
                        if (column > 0) writer.write(',');
                        writer.write(field(row.get(column)));
                    }
                }
                writer.write("\r\n");
            }
        }
        writer.flush();
    }

    private static String field(Object value) {
        if (value == null) return "";
        String text;
        if (value instanceof BigDecimal) {
            text = ((BigDecimal) value).toPlainString();
        } else {
            text = String.valueOf(value);
        }
        if (text.indexOf(',') < 0 && text.indexOf('"') < 0
                && text.indexOf('\r') < 0 && text.indexOf('\n') < 0) {
            return text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }
}
