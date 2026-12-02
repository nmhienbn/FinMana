package com.finmana.app.data.export;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** A small, dependency-free XLSX writer for tabular String and numeric values. */
public final class XlsxWriter {
    private static final int MAX_COLUMNS = 16_384;

    private XlsxWriter() {}

    /**
     * Writes one worksheet with a bold, frozen first row. Long cells use the #,##0 number format.
     * The supplied stream is flushed and the archive is finished, but the stream is not closed.
     */
    public static void write(OutputStream output, List<? extends List<?>> rows, String sheetName)
            throws IOException {
        if (output == null) throw new IllegalArgumentException("output == null");
        if (sheetName == null || sheetName.isEmpty()) {
            throw new IllegalArgumentException("sheetName is required");
        }
        int columns = columnCount(rows);
        if (columns > MAX_COLUMNS) throw new IllegalArgumentException("Too many columns: " + columns);

        ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8);
        entry(zip, "[Content_Types].xml", contentTypes());
        entry(zip, "_rels/.rels", rootRelationships());
        entry(zip, "xl/workbook.xml", workbook(sheetName));
        entry(zip, "xl/_rels/workbook.xml.rels", workbookRelationships());
        entry(zip, "xl/styles.xml", styles());
        entry(zip, "xl/worksheets/sheet1.xml", sheet(rows, columns));
        zip.finish();
        zip.flush();
    }

    private static int columnCount(List<? extends List<?>> rows) {
        if (rows == null) return 0;
        int result = 0;
        for (List<?> row : rows) {
            if (row != null) result = Math.max(result, row.size());
        }
        return result;
    }

    private static void entry(ZipOutputStream zip, String name, String xml) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(xml.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String contentTypes() {
        return declaration()
            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
            + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
            + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
            + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
            + "</Types>";
    }

    private static String rootRelationships() {
        return declaration()
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
            + "</Relationships>";
    }

    private static String workbook(String sheetName) {
        return declaration()
            + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
            + "<workbookPr date1904=\"false\"/>"
            + "<bookViews><workbookView activeTab=\"0\"/></bookViews>"
            + "<sheets><sheet name=\"" + escape(sheetName)
            + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets>"
            + "</workbook>";
    }

    private static String workbookRelationships() {
        return declaration()
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
            + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
            + "</Relationships>";
    }

    private static String styles() {
        return declaration()
            + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
            + "<numFmts count=\"1\"><numFmt numFmtId=\"164\" formatCode=\"#,##0\"/></numFmts>"
            + "<fonts count=\"2\">"
            + "<font><sz val=\"11\"/><name val=\"Calibri\"/><family val=\"2\"/></font>"
            + "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/><family val=\"2\"/></font>"
            + "</fonts>"
            + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill>"
            + "<fill><patternFill patternType=\"gray125\"/></fill></fills>"
            + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
            + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
            + "<cellXfs count=\"3\">"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>"
            + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
            + "</cellXfs>"
            + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
            + "</styleSheet>";
    }

    private static String sheet(List<? extends List<?>> rows, int columns) {
        int rowCount = rows == null ? 0 : rows.size();
        int dimensionColumns = Math.max(1, columns);
        StringBuilder xml = new StringBuilder(4096);
        xml.append(declaration())
            .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
            .append("<dimension ref=\"A1:").append(columnName(dimensionColumns - 1))
            .append(Math.max(1, rowCount)).append("\"/>")
            .append("<sheetViews><sheetView workbookViewId=\"0\">")
            .append("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>")
            .append("<selection pane=\"bottomLeft\" activeCell=\"A2\" sqref=\"A2\"/>")
            .append("</sheetView></sheetViews>")
            .append("<sheetFormatPr defaultRowHeight=\"15\"/>")
            .append(columnWidths(rows, dimensionColumns))
            .append("<sheetData>");
        if (rows != null) {
            for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
                List<?> row = rows.get(rowIndex);
                xml.append("<row r=\"").append(rowIndex + 1).append("\">");
                if (row != null) {
                    for (int column = 0; column < row.size(); column++) {
                        cell(xml, reference(column, rowIndex), row.get(column), rowIndex == 0);
                    }
                }
                xml.append("</row>");
            }
        }
        return xml.append("</sheetData></worksheet>").toString();
    }

    private static String columnWidths(List<? extends List<?>> rows, int columns) {
        int[] widths = new int[columns];
        for (int column = 0; column < columns; column++) widths[column] = 10;
        if (rows != null) {
            for (List<?> row : rows) {
                if (row == null) continue;
                for (int column = 0; column < row.size(); column++) {
                    Object value = row.get(column);
                    int length = value == null ? 0 : String.valueOf(value).codePointCount(0,
                        String.valueOf(value).length());
                    widths[column] = Math.min(40, Math.max(widths[column], length + 2));
                }
            }
        }
        StringBuilder xml = new StringBuilder("<cols>");
        for (int column = 0; column < columns; column++) {
            xml.append("<col min=\"").append(column + 1).append("\" max=\"")
                .append(column + 1).append("\" width=\"").append(widths[column])
                .append("\" customWidth=\"1\"/>");
        }
        return xml.append("</cols>").toString();
    }

    private static void cell(StringBuilder xml, String reference, Object value, boolean header) {
        xml.append("<c r=\"").append(reference).append("\"");
        if (header) xml.append(" s=\"1\"");
        if (value instanceof Number && isFinite((Number) value)) {
            if (value instanceof Long && !header) xml.append(" s=\"2\"");
            xml.append("><v>").append(number((Number) value)).append("</v></c>");
        } else {
            if (!header && value instanceof Long) xml.append(" s=\"2\"");
            xml.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                .append(escape(value == null ? "" : String.valueOf(value)))
                .append("</t></is></c>");
        }
    }

    private static boolean isFinite(Number value) {
        return !(value instanceof Double && !Double.isFinite(value.doubleValue()))
            && !(value instanceof Float && !Float.isFinite(value.floatValue()));
    }

    private static String number(Number value) {
        return value instanceof BigDecimal ? ((BigDecimal) value).toPlainString() : value.toString();
    }

    private static String reference(int column, int row) {
        return columnName(column) + (row + 1);
    }

    private static String columnName(int column) {
        StringBuilder result = new StringBuilder();
        int value = column + 1;
        while (value > 0) {
            value--;
            result.insert(0, (char) ('A' + value % 26));
            value /= 26;
        }
        return result.toString();
    }

    private static String declaration() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
    }

    /** Escapes XML metacharacters and removes code points forbidden by XML 1.0. */
    static String escape(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int offset = 0; offset < value.length();) {
            int codePoint = value.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (!validXml(codePoint)) continue;
            switch (codePoint) {
                case '&': result.append("&amp;"); break;
                case '<': result.append("&lt;"); break;
                case '>': result.append("&gt;"); break;
                case '"': result.append("&quot;"); break;
                case '\'': result.append("&apos;"); break;
                default: result.appendCodePoint(codePoint);
            }
        }
        return result.toString();
    }

    private static boolean validXml(int codePoint) {
        return codePoint == 0x9 || codePoint == 0xA || codePoint == 0xD
            || (codePoint >= 0x20 && codePoint <= 0xD7FF)
            || (codePoint >= 0xE000 && codePoint <= 0xFFFD)
            || (codePoint >= 0x10000 && codePoint <= 0x10FFFF);
    }
}
