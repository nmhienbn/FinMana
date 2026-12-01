package com.finmana.app.data.importer;

import java.text.Normalizer;
import java.util.Locale;

/** Text normalization shared by statement header and terminal-row detection. */
public final class TextNorm {
    private TextNorm() {
    }

    public static String norm(String value) {
        if (value == null) return "";
        String text = value.replace("_x000D_", " ")
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace('\u00A0', ' ')
            .replace('đ', 'd')
            .replace('Đ', 'D');
        text = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "");
        return text.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }
}
