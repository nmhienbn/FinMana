package com.finmana.app.data.importer;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Reads the first worksheet from an XLSX archive without external dependencies. */
public final class XlsxReader {
    private static final String WORKBOOK = "xl/workbook.xml";
    private static final String WORKBOOK_RELS = "xl/_rels/workbook.xml.rels";
    private static final String SHARED_STRINGS = "xl/sharedStrings.xml";
    private static final String FALLBACK_SHEET = "xl/worksheets/sheet1.xml";
    private static final String RELATIONSHIP_NS =
        "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    public List<List<String>> read(InputStream input) throws IOException {
        if (input == null) throw new IllegalArgumentException("input == null");
        Map<String, byte[]> entries = readEntries(input);
        try {
            List<String> sharedStrings = readSharedStrings(entries.get(SHARED_STRINGS));
            String sheetPath = findFirstSheetPath(
                entries.get(WORKBOOK), entries.get(WORKBOOK_RELS));
            byte[] sheet = sheetPath == null ? null : entries.get(sheetPath);
            if (sheet == null) sheet = entries.get(FALLBACK_SHEET);
            return sheet == null ? new ArrayList<>() : readSheet(sheet, sharedStrings);
        } catch (XmlPullParserException e) {
            throw new IOException("Invalid XLSX XML", e);
        }
    }

    private static Map<String, byte[]> readEntries(InputStream input) throws IOException {
        Map<String, byte[]> entries = new HashMap<>();
        ZipInputStream zip = new ZipInputStream(new BufferedInputStream(input));
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null) {
            String name = entry.getName();
            if (WORKBOOK.equals(name) || WORKBOOK_RELS.equals(name)
                    || SHARED_STRINGS.equals(name)
                    || (name.startsWith("xl/worksheets/") && name.endsWith(".xml"))) {
                entries.put(name, readBytes(zip));
            }
            zip.closeEntry();
        }
        return entries;
    }

    private static byte[] readBytes(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return output.toByteArray();
    }

    private static String findFirstSheetPath(byte[] workbook, byte[] relationships)
            throws IOException, XmlPullParserException {
        if (workbook == null || relationships == null) return null;
        XmlPullParser parser = newParser(workbook);
        String relationshipId = null;
        for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            if (event == XmlPullParser.START_TAG && isTag(parser, "sheet")) {
                relationshipId = relationshipId(parser);
                break;
            }
        }
        if (relationshipId == null) return null;

        parser = newParser(relationships);
        for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            if (event == XmlPullParser.START_TAG && isTag(parser, "Relationship")
                    && relationshipId.equals(attribute(parser, "Id"))) {
                if ("External".equalsIgnoreCase(attribute(parser, "TargetMode"))) return null;
                return normalizeSheetPath(attribute(parser, "Target"));
            }
        }
        return null;
    }

    private static String normalizeSheetPath(String target) {
        if (target == null || target.trim().isEmpty()) return null;
        target = target.trim().replace('\\', '/');
        String path = target.startsWith("/") ? target.substring(1) : "xl/" + target;
        LinkedList<String> parts = new LinkedList<>();
        for (String part : path.split("/")) {
            if (part.isEmpty() || ".".equals(part)) continue;
            if ("..".equals(part)) {
                if (parts.isEmpty()) return null;
                parts.removeLast();
            } else {
                parts.addLast(part);
            }
        }
        StringBuilder normalized = new StringBuilder();
        for (String part : parts) {
            if (normalized.length() > 0) normalized.append('/');
            normalized.append(part);
        }
        String result = normalized.toString();
        return result.startsWith("xl/") ? result : null;
    }

    private static List<String> readSharedStrings(byte[] xml)
            throws IOException, XmlPullParserException {
        List<String> strings = new ArrayList<>();
        if (xml == null) return strings;
        XmlPullParser parser = newParser(xml);
        for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            if (event != XmlPullParser.START_TAG || !isTag(parser, "si")) continue;
            StringBuilder value = new StringBuilder();
            int childEvent;
            while ((childEvent = parser.next()) != XmlPullParser.END_DOCUMENT) {
                if (childEvent == XmlPullParser.END_TAG && isTag(parser, "si")) break;
                if (childEvent == XmlPullParser.START_TAG && isTag(parser, "t")) {
                    value.append(parser.nextText());
                }
            }
            strings.add(value.toString());
        }
        return strings;
    }

    private static List<List<String>> readSheet(byte[] xml, List<String> sharedStrings)
            throws IOException, XmlPullParserException {
        XmlPullParser parser = newParser(xml);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = null;
        int rowNumber = -1;
        int nextColumn = 0;

        for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            if (event == XmlPullParser.START_TAG && isTag(parser, "row")) {
                row = new ArrayList<>();
                rowNumber = positiveNumber(attribute(parser, "r"));
                nextColumn = 0;
            } else if (event == XmlPullParser.START_TAG && isTag(parser, "c") && row != null) {
                Cell cell = readCell(parser);
                if (rowNumber < 1) rowNumber = rowNumber(cell.reference);
                int column = columnIndex(cell.reference);
                if (column < 0) column = nextColumn;
                while (row.size() < column) row.add("");
                String value = cellValue(cell, sharedStrings);
                if (row.size() == column) row.add(value);
                else row.set(column, value);
                nextColumn = column + 1;
            } else if (event == XmlPullParser.END_TAG && isTag(parser, "row") && row != null) {
                if (rowNumber < 1) rowNumber = rows.size() + 1;
                while (rows.size() < rowNumber - 1) rows.add(new ArrayList<>());
                rows.add(row);
                row = null;
                rowNumber = -1;
            }
        }
        return rows;
    }

    private static Cell readCell(XmlPullParser parser)
            throws IOException, XmlPullParserException {
        Cell cell = new Cell();
        cell.reference = attribute(parser, "r");
        cell.type = attribute(parser, "t");
        StringBuilder inlineText = new StringBuilder();
        for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            if (event == XmlPullParser.END_TAG && isTag(parser, "c")) break;
            if (event == XmlPullParser.START_TAG && isTag(parser, "v")) {
                cell.value = parser.nextText();
            } else if (event == XmlPullParser.START_TAG && isTag(parser, "t")) {
                inlineText.append(parser.nextText());
            }
        }
        cell.inlineText = inlineText.toString();
        return cell;
    }

    private static String cellValue(Cell cell, List<String> sharedStrings) {
        String value = cell.value == null ? "" : cell.value;
        if ("inlineStr".equals(cell.type)) return cell.inlineText;
        if ("s".equals(cell.type)) {
            try {
                int index = Integer.parseInt(value.trim());
                return index >= 0 && index < sharedStrings.size() ? sharedStrings.get(index) : "";
            } catch (NumberFormatException ignored) {
                return "";
            }
        }
        if ("b".equals(cell.type)) {
            return "1".equals(value.trim()) || "true".equalsIgnoreCase(value.trim())
                ? "TRUE" : "FALSE";
        }
        if (cell.type == null || cell.type.isEmpty() || "n".equals(cell.type)) {
            return renderNumber(value);
        }
        return value;
    }

    private static String renderNumber(String value) {
        if (value.matches("[+-]?\\d+\\.0+")) {
            return value.substring(0, value.indexOf('.'));
        }
        return value;
    }

    private static XmlPullParser newParser(byte[] xml) throws XmlPullParserException {
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        parser.setInput(new ByteArrayInputStream(xml), null);
        return parser;
    }

    private static boolean isTag(XmlPullParser parser, String expected) {
        String name = parser.getName();
        int colon = name == null ? -1 : name.indexOf(':');
        return expected.equals(colon >= 0 ? name.substring(colon + 1) : name);
    }

    private static String attribute(XmlPullParser parser, String expected) {
        for (int i = 0; i < parser.getAttributeCount(); i++) {
            String name = parser.getAttributeName(i);
            int colon = name == null ? -1 : name.indexOf(':');
            if (expected.equals(colon >= 0 ? name.substring(colon + 1) : name)) {
                return parser.getAttributeValue(i);
            }
        }
        return null;
    }

    private static String relationshipId(XmlPullParser parser) {
        for (int i = 0; i < parser.getAttributeCount(); i++) {
            String name = parser.getAttributeName(i);
            if ("id".equals(name) || "r:id".equals(name)) {
                String namespace = parser.getAttributeNamespace(i);
                if ("r:id".equals(name) || RELATIONSHIP_NS.equals(namespace)
                        || "r".equals(parser.getAttributePrefix(i))) {
                    return parser.getAttributeValue(i);
                }
            }
        }
        return null;
    }

    private static int positiveNumber(String value) {
        if (value == null) return -1;
        try {
            int number = Integer.parseInt(value);
            return number > 0 ? number : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static int rowNumber(String reference) {
        if (reference == null) return -1;
        int i = 0;
        while (i < reference.length()
                && Character.isLetter(reference.charAt(i))) i++;
        if (i == reference.length()) return -1;
        return positiveNumber(reference.substring(i));
    }

    private static int columnIndex(String reference) {
        if (reference == null) return -1;
        int column = 0;
        int count = 0;
        for (int i = 0; i < reference.length(); i++) {
            char c = Character.toUpperCase(reference.charAt(i));
            if (c < 'A' || c > 'Z') break;
            column = column * 26 + c - 'A' + 1;
            count++;
        }
        return count == 0 ? -1 : column - 1;
    }

    private static final class Cell {
        String reference;
        String type;
        String value;
        String inlineText;
    }
}
