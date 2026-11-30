package com.finmana.app.data;

import java.text.Normalizer;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Pure helpers for stable category icons and colors. */
public final class CategoryVisuals {
    public static final String[] COLOR_KEYS = {
        "green", "teal", "blue", "indigo", "purple", "pink",
        "red", "orange", "amber", "brown", "gray"
    };
    public static final String DEFAULT_EMOJI = "🏷️";

    private static final Map<String, String> BUILT_IN_EMOJIS;
    private static final String[][] KEYWORD_EMOJIS = {
        {"cafe|ca phe|coffee", "☕"},
        {"an|com|bun|pho|lau", "🍜"},
        {"tra sua|banh|snack", "🧋"},
        {"xe|grab|taxi|bus", "🛵"},
        {"xang", "⛽"},
        {"nha|tro|thue", "🏠"},
        {"dien|nuoc", "💡"},
        {"thuoc|benh|kham", "💊"},
        {"hoc|sach|khoa", "📚"},
        {"game|phim|giai tri", "🎮"},
        {"qua", "🎁"},
        {"luong", "💼"},
        {"dau tu|chung khoan|crypto", "📈"},
        {"tiet kiem", "🐷"},
        {"no|vay", "💸"},
        {"the thao|gym|cau long", "🏸"}
    };

    static {
        Map<String, String> emojis = new LinkedHashMap<>();
        emojis.put("Chưa phân loại", "🏷️");
        emojis.put("Ăn uống", "🍜");
        emojis.put("Ăn vặt", "🧋");
        emojis.put("Ăn", "🍚");
        emojis.put("Đi lại", "🛵");
        emojis.put("Xăng xe", "⛽");
        emojis.put("Mua sắm", "🛍️");
        emojis.put("Nhà cửa", "🏠");
        emojis.put("Phòng trọ", "🏠");
        emojis.put("Điện nước", "💡");
        emojis.put("Hóa đơn", "🧾");
        emojis.put("Sức khỏe", "💊");
        emojis.put("Thể thao", "🏸");
        emojis.put("Giải trí", "🎮");
        emojis.put("Học tập", "📚");
        emojis.put("Du lịch", "✈️");
        emojis.put("Quà tặng", "🎁");
        emojis.put("Lương", "💼");
        emojis.put("Thưởng", "🎉");
        emojis.put("Đầu tư", "📈");
        emojis.put("Tiết kiệm", "🐷");
        emojis.put("Chi hộ", "🤝");
        emojis.put("Thu hộ", "🤝");
        emojis.put("Mua hộ", "🛒");
        emojis.put("Cho vay", "💸");
        emojis.put("Đi vay", "💸");
        emojis.put("Trả nợ", "💳");
        emojis.put("Khác (chi)", "📦");
        emojis.put("Khác (thu)", "💰");
        emojis.put("AI", "🤖");
        emojis.put("Cà phê", "☕");
        emojis.put("Điện thoại", "📱");
        emojis.put("Internet", "🌐");
        emojis.put("Bạn bè", "👫");
        emojis.put("Gia đình", "👨‍👩‍👧");
        emojis.put("Con cái", "🧸");
        emojis.put("Thú cưng", "🐶");
        emojis.put("Làm đẹp", "💄");
        emojis.put("Quần áo", "👕");
        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : emojis.entrySet()) {
            normalized.put(normalize(entry.getKey()), entry.getValue());
        }
        BUILT_IN_EMOJIS = Collections.unmodifiableMap(normalized);
    }

    private CategoryVisuals() {}

    public static String suggestEmoji(String name) {
        String normalized = normalize(name);
        String builtIn = BUILT_IN_EMOJIS.get(normalized);
        if (builtIn != null) return builtIn;
        for (String[] group : KEYWORD_EMOJIS) {
            for (String keyword : group[0].split("\\|")) {
                if (containsWholeWords(normalized, keyword)) return group[1];
            }
        }
        return DEFAULT_EMOJI;
    }

    public static String emojiFor(String name, String storedEmoji) {
        return storedEmoji == null || storedEmoji.trim().isEmpty()
            ? suggestEmoji(name) : storedEmoji;
    }

    public static String colorKeyFor(String name, String storedColor) {
        if (isColorKey(storedColor)) return storedColor;
        int hash = normalize(name).hashCode();
        return COLOR_KEYS[Math.floorMod(hash, COLOR_KEYS.length)];
    }

    private static boolean isColorKey(String color) {
        if (color == null) return false;
        for (String key : COLOR_KEYS) {
            if (key.equals(color)) return true;
        }
        return false;
    }

    private static boolean containsWholeWords(String normalizedName, String keyword) {
        String padded = " " + normalizedName + " ";
        return padded.contains(" " + keyword + " ");
    }

    private static String normalize(String value) {
        if (value == null) return "";
        String withoutAccents = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "")
            .replace('đ', 'd').replace('Đ', 'D');
        return withoutAccents.toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", " ")
            .trim();
    }
}
