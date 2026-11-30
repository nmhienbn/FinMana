package com.finmana.app.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;

public class CategoryVisualsTest {
    @Test
    public void builtInNamesUseSpecifiedEmoji() {
        assertEquals("🏷️", CategoryVisuals.suggestEmoji("Chưa phân loại"));
        assertEquals("🍜", CategoryVisuals.suggestEmoji("Ăn uống"));
        assertEquals("🧋", CategoryVisuals.suggestEmoji("Ăn vặt"));
        assertEquals("🍚", CategoryVisuals.suggestEmoji("Ăn"));
        assertEquals("⛽", CategoryVisuals.suggestEmoji("Xăng xe"));
        assertEquals("🏠", CategoryVisuals.suggestEmoji("Phòng trọ"));
        assertEquals("👨‍👩‍👧", CategoryVisuals.suggestEmoji("Gia đình"));
        assertEquals("👕", CategoryVisuals.suggestEmoji("Quần áo"));
    }

    @Test
    public void builtInLookupIgnoresCaseAndAccents() {
        assertEquals("💼", CategoryVisuals.suggestEmoji("luong"));
        assertEquals("✈️", CategoryVisuals.suggestEmoji("du lich"));
        assertEquals("☕", CategoryVisuals.suggestEmoji("CA PHE"));
    }

    @Test
    public void keywordsIgnoreCaseAndAccents() {
        assertEquals("☕", CategoryVisuals.suggestEmoji("Coffee sáng"));
        assertEquals("🍜", CategoryVisuals.suggestEmoji("Phở bò"));
        assertEquals("🧋", CategoryVisuals.suggestEmoji("Trà sữa và bánh"));
        assertEquals("🛵", CategoryVisuals.suggestEmoji("GRAB cuối tuần"));
        assertEquals("📚", CategoryVisuals.suggestEmoji("Học phí"));
        assertEquals("🏸", CategoryVisuals.suggestEmoji("Cầu lông"));
    }

    @Test
    public void keywordsMatchWholeWordsOnly() {
        assertEquals(CategoryVisuals.DEFAULT_EMOJI, CategoryVisuals.suggestEmoji("Bạn"));
        assertEquals(CategoryVisuals.DEFAULT_EMOJI, CategoryVisuals.suggestEmoji("Thanh toán"));
        assertEquals(CategoryVisuals.DEFAULT_EMOJI, CategoryVisuals.suggestEmoji("Xem phimhay"));
        assertEquals("🎮", CategoryVisuals.suggestEmoji("Xem phim hay"));
    }

    @Test
    public void punctuationDoesNotPreventWholeWordMatches() {
        assertEquals("🛒", CategoryVisuals.suggestEmoji("Mua hộ"));
        assertEquals("💸", CategoryVisuals.suggestEmoji("Nợ (ngắn hạn)"));
        assertEquals("💡", CategoryVisuals.suggestEmoji("Điện/nước"));
    }

    @Test
    public void storedEmojiWinsOnlyWhenNonBlank() {
        assertEquals("🌟", CategoryVisuals.emojiFor("Ăn uống", "🌟"));
        assertEquals("🍜", CategoryVisuals.emojiFor("Ăn uống", "  "));
        assertEquals("🍜", CategoryVisuals.emojiFor("Ăn uống", null));
    }

    @Test
    public void automaticColorIsStableAndUsesKnownKeys() {
        HashSet<String> keys = new HashSet<>(Arrays.asList(CategoryVisuals.COLOR_KEYS));
        for (String name : new String[]{"Ăn uống", "Lương", "", "Danh mục mới"}) {
            String first = CategoryVisuals.colorKeyFor(name, "");
            assertTrue(keys.contains(first));
            assertEquals(first, CategoryVisuals.colorKeyFor(name, "invalid"));
            assertEquals(first, CategoryVisuals.colorKeyFor(name, null));
        }
    }

    @Test
    public void validStoredColorWinsAndInvalidColorFallsBack() {
        assertEquals("purple", CategoryVisuals.colorKeyFor("Ăn uống", "purple"));
        assertEquals(CategoryVisuals.colorKeyFor("Ăn uống", ""),
            CategoryVisuals.colorKeyFor("Ăn uống", "purple-ish"));
    }
}
