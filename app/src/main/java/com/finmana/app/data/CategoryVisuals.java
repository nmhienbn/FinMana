package com.finmana.app.data;

import java.text.Normalizer;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Pure helpers for stable category icon keys and colors. */
public final class CategoryVisuals {
    public static final String[] COLOR_KEYS = {
        "green", "teal", "blue", "indigo", "purple", "pink",
        "red", "orange", "amber", "brown", "gray"
    };
    public static final String DEFAULT_ICON = "tag";

    private static final Map<String, String> BUILT_IN_ICONS;
    private static final Map<String, String> LEGACY_EMOJI_ICONS;
    private static final String[][] KEYWORD_ICONS = {
        {"cafe|ca phe|coffee", "coffee"},
        {"an|com|bun|pho|lau", "utensils"},
        {"tra sua|banh|snack", "cookie"},
        {"xe|grab|taxi|bus", "motorbike"},
        {"xang", "fuel"},
        {"nha|tro|thue", "house"},
        {"dien|nuoc", "zap"},
        {"thuoc|benh|kham", "heart-pulse"},
        {"hoc|sach|khoa", "graduation-cap"},
        {"game|phim|giai tri", "gamepad-2"},
        {"qua", "gift"},
        {"luong", "briefcase"},
        {"dau tu|chung khoan|crypto", "trending-up"},
        {"tiet kiem", "piggy-bank"},
        {"no|vay", "hand-coins"},
        {"the thao|gym|cau long", "dumbbell"}
    };

    static {
        Map<String, String> icons = new LinkedHashMap<>();
        icons.put("Chưa phân loại", "tag");
        icons.put("Ăn uống", "utensils");
        icons.put("Ăn vặt", "cookie");
        icons.put("Ăn", "utensils");
        icons.put("Đi lại", "motorbike");
        icons.put("Xăng xe", "fuel");
        icons.put("Mua sắm", "shopping-bag");
        icons.put("Nhà cửa", "house");
        icons.put("Phòng trọ", "house");
        icons.put("Điện nước", "zap");
        icons.put("Hóa đơn", "receipt-text");
        icons.put("Sức khỏe", "heart-pulse");
        icons.put("Thể thao", "dumbbell");
        icons.put("Giải trí", "gamepad-2");
        icons.put("Học tập", "graduation-cap");
        icons.put("Du lịch", "plane");
        icons.put("Quà tặng", "gift");
        icons.put("Lương", "briefcase");
        icons.put("Thưởng", "party-popper");
        icons.put("Đầu tư", "trending-up");
        icons.put("Tiết kiệm", "piggy-bank");
        icons.put("Chi hộ", "handshake");
        icons.put("Thu hộ", "handshake");
        icons.put("Mua hộ", "shopping-cart");
        icons.put("Cho vay", "hand-coins");
        icons.put("Đi vay", "hand-coins");
        icons.put("Trả nợ", "credit-card");
        icons.put("Khác (chi)", "package");
        icons.put("Khác (thu)", "coins");
        icons.put("AI", "sparkles");
        icons.put("Cà phê", "coffee");
        icons.put("Điện thoại", "smartphone");
        icons.put("Internet", "wifi");
        icons.put("Bạn bè", "users");
        icons.put("Gia đình", "users");
        icons.put("Con cái", "baby");
        icons.put("Thú cưng", "paw-print");
        icons.put("Làm đẹp", "sparkles");
        icons.put("Quần áo", "shirt");
        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : icons.entrySet()) {
            normalized.put(normalize(entry.getKey()), entry.getValue());
        }
        BUILT_IN_ICONS = Collections.unmodifiableMap(normalized);

        Map<String, String> legacy = new LinkedHashMap<>();
        legacy.put("🍜", "utensils");
        legacy.put("🍚", "utensils");
        legacy.put("🧋", "cookie");
        legacy.put("☕", "coffee");
        legacy.put("🍺", "beer");
        legacy.put("🍰", "cake-slice");
        legacy.put("🛵", "motorbike");
        legacy.put("🚕", "car-taxi-front");
        legacy.put("🚌", "bus");
        legacy.put("⛽", "fuel");
        legacy.put("🅿️", "parking-meter");
        legacy.put("✈️", "plane");
        legacy.put("🏠", "house");
        legacy.put("💡", "zap");
        legacy.put("💧", "droplet");
        legacy.put("🔥", "flame");
        legacy.put("📶", "wifi");
        legacy.put("🧾", "receipt-text");
        legacy.put("🛍️", "shopping-bag");
        legacy.put("👕", "shirt");
        legacy.put("👟", "footprints");
        legacy.put("💄", "sparkles");
        legacy.put("🛒", "shopping-cart");
        legacy.put("💊", "heart-pulse");
        legacy.put("🏥", "hospital");
        legacy.put("🏸", "dumbbell");
        legacy.put("🧘", "activity");
        legacy.put("🎮", "gamepad-2");
        legacy.put("🎬", "film");
        legacy.put("🎵", "music");
        legacy.put("📚", "graduation-cap");
        legacy.put("🎓", "graduation-cap");
        legacy.put("👫", "users");
        legacy.put("👨‍👩‍👧", "users");
        legacy.put("🧸", "baby");
        legacy.put("🐶", "paw-print");
        legacy.put("🎁", "gift");
        legacy.put("💼", "briefcase");
        legacy.put("💰", "coins");
        legacy.put("💸", "hand-coins");
        legacy.put("💳", "credit-card");
        legacy.put("📈", "trending-up");
        legacy.put("🐷", "piggy-bank");
        legacy.put("🤝", "handshake");
        legacy.put("🏦", "landmark");
        legacy.put("🏷️", "tag");
        legacy.put("📦", "package");
        legacy.put("🎉", "party-popper");
        legacy.put("🤖", "sparkles");
        legacy.put("📱", "smartphone");
        legacy.put("🌐", "wifi");
        Map<String, String> legacyWithoutVariants = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : legacy.entrySet()) {
            legacyWithoutVariants.put(entry.getKey().replace("\uFE0F", ""), entry.getValue());
        }
        LEGACY_EMOJI_ICONS = Collections.unmodifiableMap(legacyWithoutVariants);
    }

    private CategoryVisuals() {}

    public static String suggestIcon(String name) {
        String normalized = normalize(name);
        String builtIn = BUILT_IN_ICONS.get(normalized);
        if (builtIn != null) return builtIn;
        for (String[] group : KEYWORD_ICONS) {
            for (String keyword : group[0].split("\\|")) {
                if (containsWholeWords(normalized, keyword)) return group[1];
            }
        }
        return DEFAULT_ICON;
    }

    /** Converts stored icon keys and all legacy category emoji to a known Lucide key. */
    public static String iconKeyFor(String stored, String name) {
        String value = stored == null ? "" : stored.trim();
        if (CategoryIconSet.isKnown(value)) return value;
        String legacy = LEGACY_EMOJI_ICONS.get(value);
        if (legacy == null) legacy = LEGACY_EMOJI_ICONS.get(value.replace("\uFE0F", ""));
        return legacy == null ? suggestIcon(name) : legacy;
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
