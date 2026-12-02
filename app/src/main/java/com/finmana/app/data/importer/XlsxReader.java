package com.finmana.app.data.importer;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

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

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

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
        } catch (SAXException | ParserConfigurationException e) {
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
            throws IOException, SAXException, ParserConfigurationException {
        if (workbook == null || relationships == null) return null;
        String relationshipId = null;
        for (Element sheet : elements(document(workbook).getDocumentElement(), "sheet")) {
            relationshipId = relationshipId(sheet);
            break;
        }
        if (relationshipId == null) return null;

        for (Element relationship : elements(
                document(relationships).getDocumentElement(), "Relationship")) {
            if (relationshipId.equals(attribute(relationship, "Id"))) {
                if ("External".equalsIgnoreCase(attribute(relationship, "TargetMode"))) return null;
                return normalizeSheetPath(attribute(relationship, "Target"));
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
            throws IOException, SAXException, ParserConfigurationException {
        List<String> strings = new ArrayList<>();
        if (xml == null) return strings;
        for (Element item : elements(document(xml).getDocumentElement(), "si")) {
            StringBuilder value = new StringBuilder();
            for (Element text : elements(item, "t")) value.append(text.getTextContent());
            strings.add(value.toString());
        }
        return strings;
    }

    private static List<List<String>> readSheet(byte[] xml, List<String> sharedStrings)
            throws IOException, SAXException, ParserConfigurationException {
        List<List<String>> rows = new ArrayList<>();
        for (Element rowElement : elements(document(xml).getDocumentElement(), "row")) {
            List<String> row = new ArrayList<>();
            int rowNumber = positiveNumber(attribute(rowElement, "r"));
            int nextColumn = 0;
            for (Element cellElement : elements(rowElement, "c")) {
                Cell cell = readCell(cellElement);
                if (rowNumber < 1) rowNumber = rowNumber(cell.reference);
                int column = columnIndex(cell.reference);
                if (column < 0) column = nextColumn;
                while (row.size() < column) row.add("");
                String value = cellValue(cell, sharedStrings);
                if (row.size() == column) row.add(value);
                else row.set(column, value);
                nextColumn = column + 1;
            }
            if (rowNumber < 1) rowNumber = rows.size() + 1;
            while (rows.size() < rowNumber - 1) rows.add(new ArrayList<>());
            rows.add(row);
        }
        return rows;
    }

    private static Cell readCell(Element element) {
        Cell cell = new Cell();
        cell.reference = attribute(element, "r");
        cell.type = attribute(element, "t");
        StringBuilder inlineText = new StringBuilder();
        for (Element value : elements(element, "v")) cell.value = value.getTextContent();
        for (Element text : elements(element, "t")) inlineText.append(text.getTextContent());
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

    private static Document document(byte[] xml)
            throws IOException, SAXException, ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setExpandEntityReferences(false);
        // Statement files are untrusted: never resolve DTDs or external entities.
        trySetFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true);
        trySetFeature(factory, "http://xml.org/sax/features/external-general-entities", false);
        trySetFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    private static void trySetFeature(DocumentBuilderFactory factory, String name, boolean value) {
        try {
            factory.setFeature(name, value);
        } catch (ParserConfigurationException | RuntimeException ignored) {
            // Not every platform parser knows every feature; entity expansion stays disabled.
        }
    }

    private static List<Element> elements(Element parent, String expected) {
        List<Element> result = new ArrayList<>();
        if (parent == null) return result;
        NodeList children = parent.getChildNodes();
        for (int index = 0; index < children.getLength(); index++) {
            Node child = children.item(index);
            if (child.getNodeType() != Node.ELEMENT_NODE) continue;
            Element element = (Element) child;
            String name = element.getNodeName();
            int colon = name == null ? -1 : name.indexOf(':');
            if (expected.equals(colon >= 0 ? name.substring(colon + 1) : name)) {
                result.add(element);
            }
            result.addAll(elements(element, expected));
        }
        return result;
    }

    private static String attribute(Element element, String expected) {
        if (element.hasAttribute(expected)) return element.getAttribute(expected);
        NamedNodeMap attributes = element.getAttributes();
        for (int index = 0; index < attributes.getLength(); index++) {
            Node attribute = attributes.item(index);
            String name = attribute.getNodeName();
            int colon = name == null ? -1 : name.indexOf(':');
            if (expected.equals(colon >= 0 ? name.substring(colon + 1) : name)) {
                return attribute.getNodeValue();
            }
        }
        return null;
    }

    private static String relationshipId(Element element) {
        if (element.hasAttributeNS(RELATIONSHIP_NS, "id")) {
            return element.getAttributeNS(RELATIONSHIP_NS, "id");
        }
        return element.hasAttribute("r:id") ? element.getAttribute("r:id") : null;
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
