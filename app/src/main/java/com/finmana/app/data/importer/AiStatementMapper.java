package com.finmana.app.data.importer;

import android.os.Looper;

import com.finmana.app.data.AppSettings;
import com.finmana.app.data.SettingsStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** Uses AI only to identify statement columns; transaction values are always parsed locally. */
public class AiStatementMapper {
    private static final MediaType JSON_MT = MediaType.get("application/json");
    private static final Set<String> BANKS = new HashSet<>(Arrays.asList(
        "mb", "bidv", "vcb", "tcb", "vietinbank", "tpbank", "acb", "other"));

    private final SettingsStore settingsStore;
    private final OkHttpClient client = new OkHttpClient();

    public AiStatementMapper(SettingsStore settingsStore) {
        this.settingsStore = settingsStore;
    }

    public boolean isConfigured() {
        AppSettings settings = settingsStore.get();
        return isConfigured(settings);
    }

    public static boolean isConfigured(AppSettings settings) {
        return settings != null && !settings.apiUrl.trim().isEmpty()
            && !settings.apiKey.trim().isEmpty() && !settings.aiModel.trim().isEmpty();
    }

    /** Must be called off the main thread. Returns null when settings, response or mapping is invalid. */
    public StatementLayout map(List<List<String>> rows, String fileName, ZoneId zoneId) {
        AppSettings settings = settingsStore.get();
        if (!isConfigured(settings) || Looper.myLooper() == Looper.getMainLooper()) return null;

        String prompt = "Map this bank statement to columns. Only identify columns; never assign categories. "
            + "Return JSON only in this exact shape (all indexes 0-based, -1 when absent):\n"
            + "{\"headerRow\":0,\"dataStartRow\":1,\"date\":0,\"debit\":1,\"credit\":2,"
            + "\"amount\":-1,\"description\":3,\"reference\":4,\"counterparty\":5,"
            + "\"counterpartyBank\":6,\"bank\":\"mb|bidv|vcb|tcb|vietinbank|tpbank|acb|other\"}\n"
            + "File: " + (fileName == null ? "" : fileName) + "\nTSV:\n" + sanitizedTsv(rows);

        try {
            JSONObject body = new JSONObject()
                .put("model", settings.aiModel)
                .put("temperature", 0)
                .put("messages", new JSONArray().put(new JSONObject()
                    .put("role", "user")
                    .put("content", prompt)));
            Request request = new Request.Builder()
                .url(settings.apiUrl)
                .header("Authorization", "Bearer " + settings.apiKey)
                .post(RequestBody.create(body.toString(), JSON_MT))
                .build();

            try (Response response = client.newCall(request).execute()) {
                if (!response.isSuccessful()) throw new IOException("AI HTTP " + response.code());
                String responseBody = response.body() != null ? response.body().string() : "";
                JSONObject envelope = new JSONObject(responseBody);
                String content = envelope.getJSONArray("choices")
                    .getJSONObject(0).getJSONObject("message").getString("content");
                int start = content.indexOf('{');
                int end = content.lastIndexOf('}');
                if (start < 0 || end <= start) return null;
                StatementLayout layout = readLayout(new JSONObject(content.substring(start, end + 1)));
                if (layout == null || StatementRowParser.parse(rows, layout, zoneId).isEmpty()) return null;
                return layout;
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private static StatementLayout readLayout(JSONObject json) {
        int headerRow = json.optInt("headerRow", -1);
        int dataStartRow = json.optInt("dataStartRow", -1);
        int date = json.optInt("date", -1);
        int debit = json.optInt("debit", -1);
        int credit = json.optInt("credit", -1);
        int amount = json.optInt("amount", -1);
        String bank = json.optString("bank", "").toLowerCase();
        if (headerRow < 0 || dataStartRow <= headerRow || date < 0
                || !((debit >= 0 && credit >= 0) || amount >= 0) || !BANKS.contains(bank)) {
            return null;
        }
        StatementLayout layout = new StatementLayout();
        layout.headerRow = headerRow;
        layout.dataStartRow = dataStartRow;
        layout.dateCol = date;
        layout.debitCol = debit;
        layout.creditCol = credit;
        layout.amountCol = amount;
        layout.descriptionCol = nonNegativeOrMinusOne(json.optInt("description", -1));
        layout.referenceCol = nonNegativeOrMinusOne(json.optInt("reference", -1));
        layout.counterpartyCol = nonNegativeOrMinusOne(json.optInt("counterparty", -1));
        layout.counterpartyBankCol = nonNegativeOrMinusOne(json.optInt("counterpartyBank", -1));
        layout.bankKey = bank;
        return layout;
    }

    private static int nonNegativeOrMinusOne(int value) {
        return value >= 0 ? value : -1;
    }

    private static String sanitizedTsv(List<List<String>> rows) {
        StringBuilder text = new StringBuilder();
        int rowCount = Math.min(40, rows.size());
        for (int i = 0; i < rowCount; i++) {
            if (i > 0) text.append('\n');
            List<String> row = rows.get(i);
            for (int c = 0; c < row.size(); c++) {
                if (c > 0) text.append('\t');
                String cell = row.get(c) == null ? "" : row.get(c);
                cell = cell.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ')
                    .replaceAll("[0-9]{6,}", "#");
                if (cell.length() > 25) cell = cell.substring(0, 25);
                text.append(cell);
            }
        }
        return text.toString();
    }
}
