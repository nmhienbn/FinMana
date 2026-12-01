package com.finmana.app.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class CategoryIconSetTest {
    @Test
    public void everyDrawableKeyAppearsExactlyOnceInSections() throws Exception {
        Path source = Paths.get("tools", "lucide_category_icons.txt");
        if (!Files.exists(source)) source = Paths.get("..", "tools", "lucide_category_icons.txt");
        assertTrue("Missing tools/lucide_category_icons.txt", Files.exists(source));

        List<String> sectionKeys = new java.util.ArrayList<>();
        for (CategoryIconSet.Section section : CategoryIconSet.sections()) {
            sectionKeys.addAll(section.keys());
        }
        assertEquals(sectionKeys, CategoryIconSet.keys());
        assertEquals(sectionKeys.size(), new HashSet<>(sectionKeys).size());

        int expectedCount = 0;
        for (String line : Files.readAllLines(source)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            String key = trimmed.split("\\s+")[1];
            expectedCount++;
            int occurrences = 0;
            for (String actual : sectionKeys) {
                if (key.equals(actual)) occurrences++;
            }
            assertEquals("Wrong section occurrence count for " + key, 1, occurrences);
        }
        assertEquals(expectedCount, sectionKeys.size());
    }

    @Test
    public void keysAndSectionsAreStableAndUnique() {
        Set<String> keys = new HashSet<>(CategoryIconSet.keys());
        assertEquals(CategoryIconSet.keys().size(), keys.size());
        assertEquals(10, CategoryIconSet.sections().size());
        for (String key : CategoryIconSet.keys()) {
            assertTrue(CategoryIconSet.isKnown(key));
        }
        assertFalse(CategoryIconSet.isKnown("not-a-lucide-icon"));
    }

    @Test
    public void searchMatchesVietnameseAccentsAndEnglish() {
        assertTrue(CategoryIconSet.matches("utensils", "an uong"));
        assertTrue(CategoryIconSet.matches("utensils", "ĂN UỐNG"));
        assertTrue(CategoryIconSet.matches("utensils", "cơm"));
        assertTrue(CategoryIconSet.matches("utensils", "meal"));
        assertTrue(CategoryIconSet.matches("heart-pulse", "suc khoe"));
        assertTrue(CategoryIconSet.matches("heart-pulse", "SỨC KHOẺ"));
        assertFalse(CategoryIconSet.matches("coffee", "xăng"));
        assertTrue(CategoryIconSet.matches("coffee", ""));
    }
}
