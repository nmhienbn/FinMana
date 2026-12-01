package com.finmana.app.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;

public class CategoryVisualsTest {
    @Test
    public void builtInNamesUseSpecifiedIcons() {
        assertEquals("tag", CategoryVisuals.suggestIcon("Chưa phân loại"));
        assertEquals("utensils", CategoryVisuals.suggestIcon("Ăn uống"));
        assertEquals("cookie", CategoryVisuals.suggestIcon("Ăn vặt"));
        assertEquals("utensils", CategoryVisuals.suggestIcon("Ăn"));
        assertEquals("fuel", CategoryVisuals.suggestIcon("Xăng xe"));
        assertEquals("house", CategoryVisuals.suggestIcon("Phòng trọ"));
        assertEquals("users", CategoryVisuals.suggestIcon("Gia đình"));
        assertEquals("shirt", CategoryVisuals.suggestIcon("Quần áo"));
        assertEquals("heart-pulse", CategoryVisuals.suggestIcon("Sức khỏe"));
        assertEquals("hand-coins", CategoryVisuals.suggestIcon("Cho vay"));
        assertEquals("sparkles", CategoryVisuals.suggestIcon("AI"));
    }

    @Test
    public void builtInLookupIgnoresCaseAndAccents() {
        assertEquals("briefcase", CategoryVisuals.suggestIcon("luong"));
        assertEquals("plane", CategoryVisuals.suggestIcon("du lich"));
        assertEquals("coffee", CategoryVisuals.suggestIcon("CA PHE"));
    }

    @Test
    public void keywordsIgnoreCaseAndAccents() {
        assertEquals("coffee", CategoryVisuals.suggestIcon("Coffee sáng"));
        assertEquals("utensils", CategoryVisuals.suggestIcon("Phở bò"));
        assertEquals("cookie", CategoryVisuals.suggestIcon("Trà sữa và bánh"));
        assertEquals("motorbike", CategoryVisuals.suggestIcon("GRAB cuối tuần"));
        assertEquals("graduation-cap", CategoryVisuals.suggestIcon("Học phí"));
        assertEquals("dumbbell", CategoryVisuals.suggestIcon("Cầu lông"));
    }

    @Test
    public void keywordsMatchWholeWordsOnly() {
        assertEquals(CategoryVisuals.DEFAULT_ICON, CategoryVisuals.suggestIcon("Bạn"));
        assertEquals(CategoryVisuals.DEFAULT_ICON, CategoryVisuals.suggestIcon("Thanh toán"));
        assertEquals(CategoryVisuals.DEFAULT_ICON, CategoryVisuals.suggestIcon("Xem phimhay"));
        assertEquals("gamepad-2", CategoryVisuals.suggestIcon("Xem phim hay"));
    }

    @Test
    public void punctuationDoesNotPreventWholeWordMatches() {
        assertEquals("shopping-cart", CategoryVisuals.suggestIcon("Mua hộ"));
        assertEquals("hand-coins", CategoryVisuals.suggestIcon("Nợ (ngắn hạn)"));
        assertEquals("zap", CategoryVisuals.suggestIcon("Điện/nước"));
    }

    @Test
    public void storedIconsAndLegacyEmojiResolveToKnownKeys() {
        assertEquals("coffee", CategoryVisuals.iconKeyFor("coffee", "Ăn uống"));
        assertEquals("utensils", CategoryVisuals.iconKeyFor("🍜", "Khác"));
        assertEquals("tag", CategoryVisuals.iconKeyFor("🏷️", "Khác"));
        assertEquals("utensils", CategoryVisuals.iconKeyFor("  ", "Ăn uống"));
        assertEquals("utensils", CategoryVisuals.iconKeyFor(null, "Ăn uống"));
        assertEquals("utensils", CategoryVisuals.iconKeyFor("🌟", "Ăn uống"));
    }

    @Test
    public void everyLegacyPickerEmojiHasAnIconMapping() {
        String[] legacyEmoji = {
            "🍜", "🍚", "🧋", "☕", "🍺", "🍰", "🛵", "🚕", "🚌", "⛽", "🅿️", "✈️",
            "🏠", "💡", "💧", "🔥", "📶", "🧾", "🛍️", "👕", "👟", "💄", "🛒",
            "💊", "🏥", "🏸", "🧘", "🎮", "🎬", "🎵", "📚", "🎓", "👫", "👨‍👩‍👧",
            "🧸", "🐶", "🎁", "💼", "💰", "💸", "💳", "📈", "🐷", "🤝", "🏦", "🏷️",
            "📦", "🎉", "🤖", "📱", "🌐"
        };
        for (String emoji : legacyEmoji) {
            assertTrue("No known icon for " + emoji,
                CategoryIconSet.isKnown(CategoryVisuals.iconKeyFor(emoji, "")));
        }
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
