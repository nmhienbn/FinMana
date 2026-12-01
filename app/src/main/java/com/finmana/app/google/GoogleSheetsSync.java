package com.finmana.app.google;

import android.accounts.Account;
import android.content.Context;

import com.finmana.app.AppLocale;
import com.finmana.app.R;
import com.finmana.app.data.Category;
import com.finmana.app.data.CategoryChangePlanner;
import com.finmana.app.data.CategoryVisuals;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.SettingsStore;
import com.finmana.app.data.TransactionType;
import com.finmana.app.data.v2.FinanceCalculatorV2;
import com.finmana.app.data.v2.ModelV2Snapshot;
import com.google.android.gms.auth.GoogleAuthUtil;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class GoogleSheetsSync {
    private static final String CATEGORIES_SHEET = "Danh mục";
    private static final String HELPER_SHEET = "_Helper";
    private static final String SPLIT_SHEET = "Tách khoản";
    private static final String LOG_TAG = "FinMana-Sync";
    private static final String DEFAULT_TIME_ZONE = "Asia/Ho_Chi_Minh";
    private static final int NUMBER_FORMAT_VERSION = 3;
    private static final String[] MONTH_LABELS = {
        "01", "02", "03", "04", "05", "06",
        "07", "08", "09", "10", "11", "12"
    };
    private static final MediaType JSON_MT = MediaType.get("application/json");
    private static final String[] SCOPES = {
        "https://www.googleapis.com/auth/drive.file",
        "https://www.googleapis.com/auth/spreadsheets"
    };
    private static final String[] HEADERS = {
        "Thời gian", "Loại", "Số tiền", "Danh mục",
        "Ghi chú", "Nguồn", "Parser", "Package", "Thông báo gốc", "Mã ĐB",
        "Ứng hộ", "Nguồn nợ", "Hoàn cho mã ĐB", "Chuyển nội bộ",
        "Từ tài khoản", "Đến tài khoản", "Phân loại nghiệp vụ", "Loại công nợ"
    };
    private static final int COL_TIME = 0, COL_TYPE = 1, COL_AMOUNT = 2,
        COL_CATEGORY = 3, COL_NOTE = 4, COL_SOURCE = 5, COL_PARSER = 6,
        COL_PACKAGE = 7, COL_RAW = 8, COL_SYNCID = 9, COL_ADVANCED = 10,
        COL_DEBT_PARTY = 11, COL_REIMBURSEMENT_FOR = 12, COL_INTERNAL = 13,
        COL_ACCOUNT_FROM = 14, COL_ACCOUNT_TO = 15, COL_PURPOSE = 16, COL_DEBT_KIND = 17;
    private static final String[] SPLIT_HEADERS = {
        HEADERS[0], "Loại", "Số tiền", "Danh mục", "Ghi chú", "Mã ĐB gốc",
        "Mã phần", "Thứ tự", "Ứng hộ", "Nguồn nợ", "Hoàn cho mã ĐB",
        HEADERS[COL_DEBT_KIND]
    };
    private static final String[] CATEGORY_HEADERS = {
        "Tên danh mục", "Loại", "Biểu tượng", "Màu"
    };
    private static final String METADATA_FIELDS = "properties.timeZone,"
        + "sheets(properties(sheetId,title),tables(tableId,name,range,columnProperties))";

    public interface DiagnosticListener {
        void onDiagnostic(String message);
    }

    public interface TransactionPushedCallback {
        void onPushed(MoneyTransaction tx);
    }

    public static class SyncStats {
        private final Context context;
        public int sheetsNormalized;
        public int appended;
        public int remotelyUpdated;
        public int pulled;
        public int syncIdsWritten;
        public int errors;

        SyncStats(Context context) {
            this.context = context;
        }

        private String quantity(int resourceId, int count) {
            return AppLocale.localizedContext(context).getResources()
                .getQuantityString(resourceId, count, count);
        }

        public String summary() {
            synchronized (this) {
                return context.getString(R.string.sync_stats_summary,
                    quantity(R.plurals.sync_stats_sheets_normalized, sheetsNormalized),
                    quantity(R.plurals.sync_stats_appended, appended),
                    quantity(R.plurals.sync_stats_remote_rows_updated, remotelyUpdated),
                    quantity(R.plurals.sync_stats_rows_pulled, pulled),
                    quantity(R.plurals.sync_stats_sync_ids_written, syncIdsWritten),
                    quantity(R.plurals.sync_stats_errors, errors));
            }
        }
    }

    /** One parsed remote split part and its location in the yearly Tách khoản tab. */
    public static final class SplitSyncRow {
        public final MoneyTransaction transaction;
        public final int sheetRowIndex;
        public final boolean needsIdUpdate;

        public SplitSyncRow(MoneyTransaction transaction, int sheetRowIndex, boolean needsIdUpdate) {
            this.transaction = transaction;
            this.sheetRowIndex = sheetRowIndex;
            this.needsIdUpdate = needsIdUpdate;
        }
    }

    private static final class SheetInfo {
        final int sheetId;
        final String title;
        String tableId = "";
        String tableName = "";
        JSONObject tableRange;
        JSONArray columnProperties = new JSONArray();

        SheetInfo(int sheetId, String title) {
            this.sheetId = sheetId;
            this.title = title;
        }

        void readTable(JSONObject table) {
            tableId = table.optString("tableId", "");
            tableName = table.optString("name", "");
            tableRange = table.optJSONObject("range");
            columnProperties = table.optJSONArray("columnProperties");
            if (columnProperties == null) columnProperties = new JSONArray();
        }
    }

    private static final class SpreadsheetState {
        final String spreadsheetId;
        String timeZone = DEFAULT_TIME_ZONE;
        final Map<String, SheetInfo> sheets = new LinkedHashMap<>();
        final Set<String> normalizedMonths = new HashSet<>();
        boolean splitSheetNormalized;

        SpreadsheetState(String spreadsheetId) {
            this.spreadsheetId = spreadsheetId;
        }
    }

    private final Context context;
    public final SettingsStore settingsStore;
    private final OkHttpClient client = new OkHttpClient();
    private final Map<String, SpreadsheetState> spreadsheetStates = new HashMap<>();
    private final Map<Integer, Set<String>> invalidSplitParentsByYear = new HashMap<>();
    private final SyncStats stats;
    private DiagnosticListener diagnosticListener;

    public GoogleSheetsSync(Context context, SettingsStore settingsStore) {
        this.context = context.getApplicationContext();
        this.settingsStore = settingsStore;
        stats = new SyncStats(this.context);
    }

    public Context localizedContext() {
        return AppLocale.localizedContext(context);
    }

    private String text(int resourceId, Object... args) {
        return localizedContext().getString(resourceId, args);
    }

    /** Starts one cache/logging scope for TransactionRepository.syncAll(). */
    public void beginSync(DiagnosticListener listener) {
        spreadsheetStates.clear();
        diagnosticListener = listener;
        synchronized (stats) {
            stats.sheetsNormalized = 0;
            stats.appended = 0;
            stats.remotelyUpdated = 0;
            stats.pulled = 0;
            stats.syncIdsWritten = 0;
            stats.errors = 0;
        }
    }

    public void endSync() {
        diagnosticListener = null;
    }

    public SyncStats getSyncStats() {
        return stats;
    }

    private void log(String message) {
        android.util.Log.d(LOG_TAG, message);
        DiagnosticListener listener = diagnosticListener;
        if (listener != null) listener.onDiagnostic(message);
    }

    private void logError(String message, Exception error) {
        synchronized (stats) { stats.errors++; }
        android.util.Log.w(LOG_TAG, message, error);
        String detail = error.getMessage();
        log(detail == null || detail.isEmpty() ? message
            : text(R.string.sync_log_error_with_detail, message, detail));
    }

    private static String sheetRange(String sheetName, String cellRange) {
        return "'" + sheetName + "'!" + cellRange;
    }

    private static boolean isFileGoneError(IOException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        return msg.contains("HTTP 404") || msg.contains("trashed");
    }

    private static boolean isMissingSheetError(IOException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        return msg.contains("HTTP 404")
            || (msg.contains("HTTP 400") && msg.contains("Unable to parse range"));
    }

    public String token() throws Exception {
        GoogleSignInAccount signedIn = GoogleSignIn.getLastSignedInAccount(context);
        if (signedIn == null) {
            throw new IllegalStateException(text(R.string.sync_google_sign_in_required));
        }
        Account account = signedIn.getAccount();
        if (account == null) account = new Account(signedIn.getEmail(), GoogleAuthUtil.GOOGLE_ACCOUNT_TYPE);
        StringBuilder scopeStr = new StringBuilder("oauth2:");
        for (int i = 0; i < SCOPES.length; i++) {
            if (i > 0) scopeStr.append(" ");
            scopeStr.append(SCOPES[i]);
        }
        return GoogleAuthUtil.getToken(context, account, scopeStr.toString());
    }

    public String ensureFolder(String token) throws Exception {
        String existing = settingsStore.get().driveFolderId;
        if (!existing.isEmpty()) {
            try {
                JSONObject f = get(token, "https://www.googleapis.com/drive/v3/files/"
                    + existing + "?fields=id,trashed");
                if (f.optBoolean("trashed", false)) throw new IOException("trashed");
                return existing;
            } catch (IOException e) {
                if (isFileGoneError(e)) settingsStore.saveGoogle("");
                else throw e;
            }
        }
        String query = URLEncoder.encode("name='FinMana' and "
            + "mimeType='application/vnd.google-apps.folder' and trashed=false", "UTF-8");
        JSONObject result = get(token, "https://www.googleapis.com/drive/v3/files?q=" + query
            + "&spaces=drive&fields=files(id)&pageSize=1");
        JSONArray files = result.optJSONArray("files");
        if (files != null && files.length() > 0) {
            String folderId = files.getJSONObject(0).getString("id");
            settingsStore.saveGoogle(folderId);
            return folderId;
        }
        String folderId = createDriveFile(token, new JSONObject()
            .put("name", "FinMana")
            .put("mimeType", "application/vnd.google-apps.folder"));
        settingsStore.saveGoogle(folderId);
        return folderId;
    }

    public boolean ensureYearlySpreadsheet(String token, int year) throws Exception {
        String existing = settingsStore.getSpreadsheetIdForYear(year);
        if (!existing.isEmpty()) {
            try {
                JSONObject file = get(token, "https://www.googleapis.com/drive/v3/files/"
                    + existing + "?fields=id,trashed");
                if (file.optBoolean("trashed", false)) throw new IOException("trashed");
                prepareSpreadsheet(token, existing, year, false);
                log(text(R.string.sync_found_spreadsheet_saved, year, existing));
                return false;
            } catch (IOException e) {
                if (isFileGoneError(e)) {
                    settingsStore.saveSpreadsheetIdForYear(year, "");
                    spreadsheetStates.remove(existing);
                } else {
                    throw e;
                }
            }
        }

        String folderId = ensureFolder(token);
        String spreadsheetName = "FinMana " + year;
        // Never attach a same-named spreadsheet from another Drive folder.
        String queryText = "name='" + spreadsheetName
            + "' and mimeType='application/vnd.google-apps.spreadsheet' and '"
            + folderId + "' in parents and trashed=false";
        String query = URLEncoder.encode(queryText, "UTF-8");
        JSONObject search = get(token, "https://www.googleapis.com/drive/v3/files?q=" + query
            + "&spaces=drive&fields=files(id,parents)&pageSize=10");
        JSONArray files = search.optJSONArray("files");
        if (files != null && files.length() > 0) {
            String foundId = files.getJSONObject(0).getString("id");
            settingsStore.saveSpreadsheetIdForYear(year, foundId);
            prepareSpreadsheet(token, foundId, year, false);
            log(text(R.string.sync_found_spreadsheet, year));
            return false;
        }

        String spreadsheetId = createDriveFile(token, new JSONObject()
            .put("name", spreadsheetName)
            .put("mimeType", "application/vnd.google-apps.spreadsheet")
            .put("parents", new JSONArray().put(folderId)));
        settingsStore.saveSpreadsheetIdForYear(year, spreadsheetId);
        log(text(R.string.sync_created_spreadsheet, year));

        // A newly-created Google spreadsheet has one grid sheet whose ID is zero.
        renameDefaultSheet(token, spreadsheetId, "01");
        prepareSpreadsheet(token, spreadsheetId, year, true);
        return true;
    }

    private void prepareSpreadsheet(String token, String spreadsheetId, int year,
                                    boolean newSpreadsheet) throws Exception {
        SpreadsheetState state = getSpreadsheetState(token, spreadsheetId);
        ensureAllSheets(token, state, newSpreadsheet);
        ensureCategoriesSheet(token, state);
        if (newSpreadsheet) seedCategoriesFromPreviousYear(token, year, spreadsheetId);
        ensureSplitSheet(token, state);
        ensureCurrentMonthTable(token, state, year);
    }

    private SpreadsheetState getSpreadsheetState(String token, String spreadsheetId) throws Exception {
        SpreadsheetState state = spreadsheetStates.get(spreadsheetId);
        if (state != null) return state;
        String fields = URLEncoder.encode(METADATA_FIELDS, "UTF-8");
        JSONObject metadata = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
            + spreadsheetId + "?fields=" + fields);
        state = new SpreadsheetState(spreadsheetId);
        JSONObject properties = metadata.optJSONObject("properties");
        if (properties != null && !properties.optString("timeZone", "").isEmpty()) {
            state.timeZone = properties.getString("timeZone");
        }
        JSONArray sheets = metadata.optJSONArray("sheets");
        if (sheets != null) {
            for (int i = 0; i < sheets.length(); i++) {
                JSONObject sheet = sheets.getJSONObject(i);
                JSONObject props = sheet.optJSONObject("properties");
                if (props == null) continue;
                SheetInfo info = new SheetInfo(props.getInt("sheetId"), props.getString("title"));
                JSONArray tables = sheet.optJSONArray("tables");
                if (tables != null && tables.length() > 0) info.readTable(tables.getJSONObject(0));
                state.sheets.put(info.title, info);
            }
        }
        spreadsheetStates.put(spreadsheetId, state);
        log(text(R.string.sync_metadata_read, spreadsheetId, state.sheets.size(), state.timeZone));
        return state;
    }

    private void ensureAllSheets(String token, SpreadsheetState state,
                                 boolean initializeFirstSheet) throws Exception {
        for (int month = 1; month <= 12; month++) {
            String title = MONTH_LABELS[month - 1];
            SheetInfo info = state.sheets.get(title);
            if (info == null) {
                info = createSheet(token, state, title);
                initializeNewMonthlySheet(token, state, info);
            } else if (initializeFirstSheet && month == 1) {
                initializeNewMonthlySheet(token, state, info);
            }
        }
        if (!state.sheets.containsKey(CATEGORIES_SHEET)) {
            SheetInfo info = createSheet(token, state, CATEGORIES_SHEET);
            initializeAuxiliarySheet(token, state.spreadsheetId, info, CATEGORY_HEADERS);
        }
        if (!state.sheets.containsKey(HELPER_SHEET)) {
            SheetInfo info = createSheet(token, state, HELPER_SHEET);
            initializeAuxiliarySheet(token, state.spreadsheetId, info,
                new String[]{"Danh mục", "Loại", "", "Phân loại nghiệp vụ", "", "Tài khoản", "", "Nguồn nợ"});
        }
    }

    private SheetInfo createSheet(String token, SpreadsheetState state, String title) throws Exception {
        JSONObject response = batchUpdate(token, state.spreadsheetId, new JSONArray().put(
            new JSONObject().put("addSheet", new JSONObject().put(
                "properties", new JSONObject().put("title", title)))));
        JSONArray replies = response.optJSONArray("replies");
        if (replies == null || replies.length() == 0) {
            throw new IOException(text(R.string.sync_add_sheet_empty_response, title));
        }
        JSONObject properties = replies.getJSONObject(0).getJSONObject("addSheet").getJSONObject("properties");
        SheetInfo info = new SheetInfo(properties.getInt("sheetId"), properties.getString("title"));
        state.sheets.put(info.title, info);
        log(text(R.string.sync_sheet_created, title));
        return info;
    }

    private void initializeNewMonthlySheet(String token, SpreadsheetState state, SheetInfo info) {
        try {
            writeFullHeaders(token, state.spreadsheetId, info.title);
            JSONArray requests = new JSONArray();
            // Format the new, still-unstructured grid first; the table is added last.
            addMonthlyFormatRequests(requests, info.sheetId);
            JSONObject table = standardTable(info, "GiaoDich_" + info.title, gridRange(info.sheetId, 2), false);
            requests.put(new JSONObject().put("addTable", new JSONObject().put("table", table)));
            JSONObject response = batchUpdate(token, state.spreadsheetId, requests);
            applyAddedTable(info, response);
            state.normalizedMonths.add(info.title);
            synchronized (stats) { stats.sheetsNormalized++; }
            log(text(R.string.sync_month_table_created, info.title, "GiaoDich_" + info.title));
        } catch (Exception e) {
            logError(text(R.string.sync_month_table_init_failed, info.title), e);
        }
        applyMonthlyNumberFormats(token, state, info);
    }

    private void initializeAuxiliarySheet(String token, String spreadsheetId,
                                          SheetInfo info, String[] headers) {
        try {
            JSONArray row = new JSONArray();
            for (String header : headers) row.put(header);
            putValues(token, spreadsheetId, sheetRange(info.title, "A1:" + columnName(headers.length) + "1"),
                new JSONArray().put(row));
            JSONObject boldHeader = new JSONObject().put("textFormat", new JSONObject().put("bold", true));
            JSONArray requests = new JSONArray()
                .put(new JSONObject().put("updateSheetProperties", new JSONObject()
                    .put("properties", new JSONObject().put("sheetId", info.sheetId)
                        .put("gridProperties", new JSONObject().put("frozenRowCount", 1)))
                    .put("fields", "gridProperties.frozenRowCount")))
                .put(repeatCellFormat(info.sheetId, 0, 1, 0, headers.length,
                    boldHeader, "userEnteredFormat.textFormat"));
            batchUpdate(token, spreadsheetId, requests);
        } catch (Exception e) {
            logError(text(R.string.sync_aux_init_failed, info.title), e);
        }
    }

    private void ensureCurrentMonthTable(String token, SpreadsheetState state, int year) throws Exception {
        java.util.Calendar now = java.util.Calendar.getInstance();
        if (year != now.get(java.util.Calendar.YEAR)) return;
        String title = MONTH_LABELS[now.get(java.util.Calendar.MONTH)];
        SheetInfo info = state.sheets.get(title);
        if (info == null) return;
        JSONArray values = readMonthValues(token, state, title);
        normalizeMonth(token, state, info, values, true);
    }

    public void ensureMonthlySheet(String token, String spreadsheetId, int month) throws Exception {
        SpreadsheetState state = getSpreadsheetState(token, spreadsheetId);
        String title = MONTH_LABELS[month - 1];
        SheetInfo info = state.sheets.get(title);
        if (info == null) {
            info = createSheet(token, state, title);
            initializeNewMonthlySheet(token, state, info);
        }
        if (!state.normalizedMonths.contains(title)) {
            JSONArray values = readMonthValues(token, state, title);
            normalizeMonth(token, state, info, values, true);
        }
    }

    public void ensureCategoriesSheet(String token, String spreadsheetId) throws Exception {
        ensureCategoriesSheet(token, getSpreadsheetState(token, spreadsheetId));
    }

    private void ensureCategoriesSheet(String token, SpreadsheetState state) throws Exception {
        if (!state.sheets.containsKey(CATEGORIES_SHEET)) {
            SheetInfo info = createSheet(token, state, CATEGORIES_SHEET);
            initializeAuxiliarySheet(token, state.spreadsheetId, info, CATEGORY_HEADERS);
            return;
        }
        repairCategoryHeadersIfNeeded(token, state.spreadsheetId);
    }

    private SheetInfo ensureSplitSheet(String token, SpreadsheetState state) throws Exception {
        SheetInfo info = state.sheets.get(SPLIT_SHEET);
        boolean created = false;
        if (info == null) {
            info = createSheet(token, state, SPLIT_SHEET);
            created = true;
        }
        if (state.splitSheetNormalized) return info;
        if (created) initializeSplitSheet(token, state, info);
        else normalizeSplitSheet(token, state, info);
        applySplitNumberFormats(token, state, info);
        return info;
    }

    private void initializeSplitSheet(String token, SpreadsheetState state,
                                      SheetInfo info) throws Exception {
        putValues(token, state.spreadsheetId, sheetRange(info.title, "A1:L1"),
            new JSONArray().put(splitHeaderRow()));
        JSONArray requests = new JSONArray();
        addSplitFormatRequests(requests, info.sheetId);
        JSONObject range = splitGridRange(info.sheetId, 2);
        JSONObject table = standardSplitTable(info, "TachKhoan", range, false);
        requests.put(new JSONObject().put("addTable", new JSONObject().put("table", table)));
        JSONObject response = batchUpdate(token, state.spreadsheetId, requests);
        applyAddedTable(info, response);
        state.splitSheetNormalized = true;
        synchronized (stats) { stats.sheetsNormalized++; }
        log(text(R.string.sync_split_table_created, SPLIT_SHEET));
    }

    private void normalizeSplitSheet(String token, SpreadsheetState state,
                                     SheetInfo info) throws Exception {
        JSONArray values = readSplitValues(token, state);
        repairSplitHeadersIfNeeded(token, state.spreadsheetId, values);
        List<GoogleSheetsUtils.RowBlock> emptyBlocks =
            findEmptyBlocks(values, SplitSheetPlanner.COLUMN_COUNT);
        if (!emptyBlocks.isEmpty()) {
            // Do not delete rows containing user notes/formulas outside the split table.
            emptyBlocks = keepFullyEmptyBlocks(emptyBlocks,
                readWholeSheetValues(token, state, SPLIT_SHEET));
        }
        JSONArray requests = new JSONArray();
        int deletedRows = 0;
        for (int i = emptyBlocks.size() - 1; i >= 0; i--) {
            GoogleSheetsUtils.RowBlock block = emptyBlocks.get(i);
            requests.put(deleteRows(info.sheetId, block.startIndex, block.endIndex));
            deletedRows += block.size();
        }
        int tableEndRow = Math.max(2, lastNonEmptyRow(values, SplitSheetPlanner.COLUMN_COUNT)
            + 1 - deletedRows);
        JSONObject desiredRange = splitGridRange(info.sheetId, tableEndRow);
        JSONArray desiredColumns;
        if (info.tableId.isEmpty()) {
            JSONObject table = standardSplitTable(info, "TachKhoan", desiredRange, false);
            desiredColumns = table.getJSONArray("columnProperties");
            requests.put(new JSONObject().put("addTable", new JSONObject().put("table", table)));
        } else {
            JSONObject table = standardSplitTable(info, info.tableName, desiredRange, true);
            desiredColumns = table.getJSONArray("columnProperties");
            requests.put(new JSONObject().put("updateTable", new JSONObject()
                .put("table", table).put("fields", "range,columnProperties")));
        }
        JSONObject response = batchUpdate(token, state.spreadsheetId, requests);
        if (info.tableId.isEmpty()) applyAddedTable(info, response);
        else {
            info.tableRange = desiredRange;
            info.columnProperties = desiredColumns;
        }
        state.splitSheetNormalized = true;
        synchronized (stats) { stats.sheetsNormalized++; }
        log(text(R.string.sync_split_table_normalized,
            SPLIT_SHEET, tableEndRow, deletedRows));
    }

    private JSONArray readSplitValues(String token, SpreadsheetState state) throws Exception {
        String range = URLEncoder.encode(sheetRange(SPLIT_SHEET, "A1:L"), "UTF-8");
        JSONObject response = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
            + state.spreadsheetId + "/values/" + range
            + "?majorDimension=ROWS&valueRenderOption=UNFORMATTED_VALUE&dateTimeRenderOption=SERIAL_NUMBER");
        JSONArray values = response.optJSONArray("values");
        return values == null ? new JSONArray() : values;
    }

    private void repairSplitHeadersIfNeeded(String token, String spreadsheetId,
                                             JSONArray values) throws Exception {
        JSONArray header = values.optJSONArray(0);
        if (header == null || isEmptyRow(header, SplitSheetPlanner.COLUMN_COUNT)) {
            putValues(token, spreadsheetId, sheetRange(SPLIT_SHEET, "A1:L1"),
                new JSONArray().put(splitHeaderRow()));
            JSONArray replacement = splitHeaderRow();
            if (values.length() == 0) values.put(replacement);
            else values.put(0, replacement);
            return;
        }
        JSONArray repairs = new JSONArray();
        for (int c = 0; c < SPLIT_HEADERS.length; c++) {
            if (cellText(header, c, "").isEmpty()) {
                repairs.put(new JSONObject()
                    .put("range", sheetRange(SPLIT_SHEET, columnName(c + 1) + "1"))
                    .put("majorDimension", "ROWS")
                    .put("values", new JSONArray().put(new JSONArray().put(SPLIT_HEADERS[c]))));
                header.put(c, SPLIT_HEADERS[c]);
            }
        }
        if (repairs.length() > 0) {
            post(token, "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId
                    + "/values:batchUpdate",
                new JSONObject().put("valueInputOption", "USER_ENTERED").put("data", repairs));
        }
    }

    private static JSONArray splitHeaderRow() {
        JSONArray row = new JSONArray();
        for (String header : SPLIT_HEADERS) row.put(header);
        return row;
    }

    private static JSONArray categoryHeaderRow() {
        JSONArray row = new JSONArray();
        for (String header : CATEGORY_HEADERS) row.put(header);
        return row;
    }

    private void repairCategoryHeadersIfNeeded(String token, String spreadsheetId) throws Exception {
        String range = URLEncoder.encode(sheetRange(CATEGORIES_SHEET, "A1:D1"), "UTF-8");
        JSONObject response = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
            + spreadsheetId + "/values/" + range);
        JSONArray values = response.optJSONArray("values");
        JSONArray header = values == null ? null : values.optJSONArray(0);
        if (header == null || isEmptyRow(header, CATEGORY_HEADERS.length)) {
            putValues(token, spreadsheetId, sheetRange(CATEGORIES_SHEET, "A1:D1"),
                new JSONArray().put(categoryHeaderRow()));
            return;
        }
        JSONArray repairs = new JSONArray();
        for (int c = 0; c < CATEGORY_HEADERS.length; c++) {
            if (!cellText(header, c, "").isEmpty()) continue;
            repairs.put(new JSONObject()
                .put("range", sheetRange(CATEGORIES_SHEET, columnName(c + 1) + "1"))
                .put("majorDimension", "ROWS")
                .put("values", new JSONArray().put(new JSONArray().put(CATEGORY_HEADERS[c]))));
        }
        if (repairs.length() > 0) {
            post(token, "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId
                    + "/values:batchUpdate",
                new JSONObject().put("valueInputOption", "USER_ENTERED").put("data", repairs));
        }
    }

    private void addSplitFormatRequests(JSONArray requests, int sheetId) throws Exception {
        requests.put(new JSONObject().put("updateSheetProperties", new JSONObject()
            .put("properties", new JSONObject().put("sheetId", sheetId)
                .put("gridProperties", new JSONObject().put("frozenRowCount", 1)))
            .put("fields", "gridProperties.frozenRowCount")));
        JSONObject headerFormat = new JSONObject()
            .put("backgroundColor", new JSONObject().put("red", 0.356).put("green", 0.329).put("blue", 0.659))
            .put("textFormat", new JSONObject().put("bold", true)
                .put("foregroundColor", new JSONObject().put("red", 1).put("green", 1).put("blue", 1)))
            .put("horizontalAlignment", "CENTER").put("verticalAlignment", "MIDDLE");
        requests.put(repeatCellFormat(sheetId, 0, 1, 0, SPLIT_HEADERS.length, headerFormat,
            "userEnteredFormat(backgroundColor,textFormat,horizontalAlignment,verticalAlignment)"));
        requests.put(dimensionRequest(sheetId, "ROWS", 0, 1, 36));
        int[] widths = {155, 90, 120, 145, 220, 220, 220, 80, 100, 160, 220, 180};
        for (int c = 0; c < widths.length; c++) {
            requests.put(dimensionRequest(sheetId, "COLUMNS", c, c + 1, widths[c]));
        }
        requests.put(repeatCellFormat(sheetId, 1, 0, 0, SPLIT_HEADERS.length,
            new JSONObject().put("verticalAlignment", "MIDDLE").put("wrapStrategy", "WRAP"),
            "userEnteredFormat(verticalAlignment,wrapStrategy)"));
    }

    private void applySplitNumberFormats(String token, SpreadsheetState state, SheetInfo info) {
        // Typed table columns (DATE_TIME / CURRENCY) control their own display; this pattern only
        // matters for non-table ranges, so send it once per sheet and format version.
        if (settingsStore.isSheetNumberFormatApplied(state.spreadsheetId, info.title,
                NUMBER_FORMAT_VERSION)) return;
        try {
            JSONObject moneyFormat = new JSONObject().put("type", "CURRENCY")
                .put("pattern", "#,##0\" ₫\"");
            JSONObject dateFormat = new JSONObject().put("type", "DATE_TIME")
                .put("pattern", "dd/MM/yyyy HH:mm:ss");
            JSONArray requests = new JSONArray()
                .put(repeatCellFormat(info.sheetId, 1, 0, SplitSheetPlanner.COL_TIME,
                    SplitSheetPlanner.COL_TIME + 1,
                    new JSONObject().put("numberFormat", dateFormat),
                    "userEnteredFormat.numberFormat"));
            for (int column : new int[]{SplitSheetPlanner.COL_AMOUNT,
                    SplitSheetPlanner.COL_ADVANCE}) {
                requests.put(repeatCellFormat(info.sheetId, 1, 0, column, column + 1,
                    new JSONObject().put("numberFormat", moneyFormat),
                    "userEnteredFormat.numberFormat"));
            }
            batchUpdate(token, state.spreadsheetId, requests);
            settingsStore.markSheetNumberFormatApplied(state.spreadsheetId, info.title,
                NUMBER_FORMAT_VERSION);
        } catch (Exception e) {
            logError(text(R.string.sync_number_format_failed, info.title), e);
        }
    }

    private JSONArray readMonthValues(String token, SpreadsheetState state, String title) throws Exception {
        String range = URLEncoder.encode(sheetRange(title, "A1:R"), "UTF-8");
        JSONObject response = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
            + state.spreadsheetId + "/values/" + range
            + "?majorDimension=ROWS&valueRenderOption=UNFORMATTED_VALUE&dateTimeRenderOption=SERIAL_NUMBER");
        JSONArray values = response.optJSONArray("values");
        return values == null ? new JSONArray() : values;
    }

    /** Normalizes one sheet in one isolated batch; a bad table never aborts other sheets. */
    private JSONArray normalizeMonth(String token, SpreadsheetState state, SheetInfo info,
                                     JSONArray values, boolean force) {
        if (state.normalizedMonths.contains(info.title)) return values;
        if (!force && !hasDataRows(values)) return values;
        // Mark this attempt so a rejected Tables request is not retried repeatedly in one sync.
        state.normalizedMonths.add(info.title);
        try {
            repairHeadersIfNeeded(token, state.spreadsheetId, info.title, values);
            List<GoogleSheetsUtils.RowBlock> emptyBlocks = findEmptyBlocks(values);
            if (!emptyBlocks.isEmpty()) {
                // A row is only deleted when it is empty across the WHOLE sheet width, not just A:R,
                // so user notes/formulas in columns beyond R are never lost.
                emptyBlocks = keepFullyEmptyBlocks(emptyBlocks,
                    readWholeSheetValues(token, state, info.title));
            }
            int deletedRows = 0;
            JSONArray requests = new JSONArray();
            for (int i = emptyBlocks.size() - 1; i >= 0; i--) {
                GoogleSheetsUtils.RowBlock block = emptyBlocks.get(i);
                requests.put(deleteRows(info.sheetId, block.startIndex, block.endIndex));
                deletedRows += block.size();
            }

            int lastNonEmptyRow = lastNonEmptyRow(values);
            int tableEndRow = Math.max(2, lastNonEmptyRow + 1 - deletedRows);
            JSONObject desiredRange = gridRange(info.sheetId, tableEndRow);
            if (info.tableId.isEmpty()) {
                JSONObject table = standardTable(info, "GiaoDich_" + info.title, desiredRange, false);
                requests.put(new JSONObject().put("addTable", new JSONObject().put("table", table)));
            } else {
                JSONObject table = standardTable(info, info.tableName, desiredRange, true);
                requests.put(new JSONObject().put("updateTable", new JSONObject()
                    .put("table", table).put("fields", "range,columnProperties")));
            }

            JSONObject response = batchUpdate(token, state.spreadsheetId, requests);
            if (info.tableId.isEmpty()) applyAddedTable(info, response);
            else info.tableRange = desiredRange;

            // Keep row indices used by pull/update in sync with the deleted grid rows.
            for (int i = emptyBlocks.size() - 1; i >= 0; i--) {
                GoogleSheetsUtils.RowBlock block = emptyBlocks.get(i);
                for (int row = block.endIndex - 1; row >= block.startIndex; row--) values.remove(row);
            }
            synchronized (stats) { stats.sheetsNormalized++; }
            log(text(R.string.sync_month_table_normalized,
                info.title, tableEndRow, deletedRows));
        } catch (Exception e) {
            logError(text(R.string.sync_month_normalize_failed, info.title), e);
        }
        applyMonthlyNumberFormats(token, state, info);
        return values;
    }

    private JSONArray readWholeSheetValues(String token, SpreadsheetState state, String title) throws Exception {
        String range = URLEncoder.encode(sheetRange(title, "A1:ZZ"), "UTF-8");
        JSONObject response = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
            + state.spreadsheetId + "/values/" + range
            + "?majorDimension=ROWS&valueRenderOption=FORMULA");
        JSONArray values = response.optJSONArray("values");
        return values == null ? new JSONArray() : values;
    }

    /** Splits candidate blocks so only rows that are empty in every column (incl. formulas) remain. */
    private static List<GoogleSheetsUtils.RowBlock> keepFullyEmptyBlocks(
            List<GoogleSheetsUtils.RowBlock> blocks, JSONArray wide) {
        List<GoogleSheetsUtils.RowBlock> result = new ArrayList<>();
        for (GoogleSheetsUtils.RowBlock block : blocks) {
            int start = -1;
            for (int r = block.startIndex; r < block.endIndex; r++) {
                JSONArray row = wide.optJSONArray(r);
                boolean empty = row == null || isEmptyRow(row, row.length());
                if (empty) {
                    if (start < 0) start = r;
                } else if (start >= 0) {
                    result.add(new GoogleSheetsUtils.RowBlock(start, r));
                    start = -1;
                }
            }
            if (start >= 0) result.add(new GoogleSheetsUtils.RowBlock(start, block.endIndex));
        }
        return result;
    }

    private static boolean hasDataRows(JSONArray values) {
        for (int r = 1; r < values.length(); r++) {
            JSONArray row = values.optJSONArray(r);
            if (row != null && !isEmptyRow(row)) return true;
        }
        return false;
    }

    private static int lastNonEmptyRow(JSONArray values) {
        return lastNonEmptyRow(values, HEADERS.length);
    }

    private static int lastNonEmptyRow(JSONArray values, int width) {
        int last = 0;
        for (int r = 0; r < values.length(); r++) {
            JSONArray row = values.optJSONArray(r);
            if (row != null && !isEmptyRow(row, width)) last = r;
        }
        return last;
    }

    private static boolean isEmptyRow(JSONArray row) {
        return isEmptyRow(row, HEADERS.length);
    }

    private static boolean isEmptyRow(JSONArray row, int width) {
        for (int c = 0; c < width; c++) {
            if (!cellText(row, c, "").isEmpty()) return false;
        }
        return true;
    }

    private static List<GoogleSheetsUtils.RowBlock> findEmptyBlocks(JSONArray values) {
        return findEmptyBlocks(values, HEADERS.length);
    }

    private static List<GoogleSheetsUtils.RowBlock> findEmptyBlocks(JSONArray values, int width) {
        List<List<?>> rows = new ArrayList<>();
        for (int r = 0; r < values.length(); r++) {
            JSONArray source = values.optJSONArray(r);
            List<Object> row = new ArrayList<>();
            if (source != null) {
                for (int c = 0; c < source.length(); c++) {
                    Object value = source.opt(c);
                    row.add(value == JSONObject.NULL ? null : value);
                }
            }
            rows.add(row);
        }
        return GoogleSheetsUtils.findInternalEmptyRowBlocks(rows, width);
    }

    private static JSONObject deleteRows(int sheetId, int start, int end) throws Exception {
        return new JSONObject().put("deleteDimension", new JSONObject().put("range", new JSONObject()
            .put("sheetId", sheetId).put("dimension", "ROWS")
            .put("startIndex", start).put("endIndex", end)));
    }

    private static JSONObject gridRange(int sheetId, int endRow) throws Exception {
        return new JSONObject().put("sheetId", sheetId)
            .put("startRowIndex", 0).put("endRowIndex", endRow)
            .put("startColumnIndex", 0).put("endColumnIndex", HEADERS.length);
    }

    private static JSONObject splitGridRange(int sheetId, int endRow) throws Exception {
        return new JSONObject().put("sheetId", sheetId)
            .put("startRowIndex", 0).put("endRowIndex", endRow)
            .put("startColumnIndex", 0).put("endColumnIndex", SPLIT_HEADERS.length);
    }

    private static JSONObject standardSplitTable(SheetInfo info, String name, JSONObject range,
                                                  boolean includeId) throws Exception {
        JSONObject table = new JSONObject().put("name", name).put("range", range);
        if (includeId) table.put("tableId", info.tableId);
        JSONArray columns = new JSONArray();
        for (int c = 0; c < SPLIT_HEADERS.length; c++) {
            String type = "TEXT";
            if (c == SplitSheetPlanner.COL_TIME) type = "DATE_TIME";
            else if (c == SplitSheetPlanner.COL_TYPE) type = "DROPDOWN";
            // Money columns use CURRENCY: a table column's type drives its display format, so a
            // separate number-format request would be overwritten on the next updateTable.
            else if (c == SplitSheetPlanner.COL_AMOUNT || c == SplitSheetPlanner.COL_ADVANCE) {
                type = "CURRENCY";
            } else if (c == SplitSheetPlanner.COL_POSITION) {
                type = "DOUBLE";
            }
            JSONObject column = new JSONObject()
                .put("columnIndex", c).put("columnName", SPLIT_HEADERS[c]).put("columnType", type);
            if (c == SplitSheetPlanner.COL_TYPE) {
                JSONArray choices = new JSONArray()
                    .put(new JSONObject().put("userEnteredValue", "INCOME"))
                    .put(new JSONObject().put("userEnteredValue", "EXPENSE"));
                column.put("dataValidationRule", new JSONObject().put("condition", new JSONObject()
                    .put("type", "ONE_OF_LIST").put("values", choices)));
            }
            columns.put(column);
        }
        table.put("columnProperties", columns);
        return table;
    }

    private static JSONObject standardTable(SheetInfo info, String name, JSONObject range,
                                            boolean includeId) throws Exception {
        JSONObject table = new JSONObject().put("name", name).put("range", range);
        if (includeId) table.put("tableId", info.tableId);
        JSONArray columns = new JSONArray();
        for (int c = 0; c < HEADERS.length; c++) {
            String type = "TEXT";
            if (c == COL_TIME) type = "DATE_TIME";
            else if (c == COL_TYPE) type = "DROPDOWN";
            else if (c == COL_AMOUNT || c == COL_ADVANCED) type = "CURRENCY"; // shown as 93.000 ₫ (vi_VN)
            JSONObject column = new JSONObject()
                .put("columnIndex", c).put("columnName", HEADERS[c]).put("columnType", type);
            if (c == COL_TYPE) {
                JSONArray choices = new JSONArray()
                    .put(new JSONObject().put("userEnteredValue", "INCOME"))
                    .put(new JSONObject().put("userEnteredValue", "EXPENSE"));
                column.put("dataValidationRule", new JSONObject().put("condition", new JSONObject()
                    .put("type", "ONE_OF_LIST").put("values", choices)));
            }
            columns.put(column);
        }
        table.put("columnProperties", columns);
        return table;
    }

    private void applyAddedTable(SheetInfo info, JSONObject response) throws Exception {
        JSONArray replies = response.optJSONArray("replies");
        if (replies == null || replies.length() == 0) {
            throw new IOException(text(R.string.sync_add_table_empty_response));
        }
        // addTable is the final request in both initialization and normalization batches.
        JSONObject reply = replies.getJSONObject(replies.length() - 1);
        JSONObject table = reply.getJSONObject("addTable").getJSONObject("table");
        info.readTable(table);
        if (info.tableId.isEmpty()) {
            throw new IOException(text(R.string.sync_add_table_missing_id));
        }
    }

    private void repairHeadersIfNeeded(String token, String spreadsheetId,
                                       String title, JSONArray values) throws Exception {
        JSONArray header = values.optJSONArray(0);
        boolean emptyHeader = header == null || isEmptyRow(header);
        if (emptyHeader) {
            writeFullHeaders(token, spreadsheetId, title);
            JSONArray replacement = headerRow();
            if (values.length() == 0) values.put(replacement);
            else values.put(0, replacement);
            return;
        }

        JSONArray repairs = new JSONArray();
        for (int c = 0; c < HEADERS.length; c++) {
            if (cellText(header, c, "").isEmpty()) {
                repairs.put(new JSONObject()
                    .put("range", sheetRange(title, columnName(c + 1) + "1"))
                    .put("majorDimension", "ROWS")
                    .put("values", new JSONArray().put(new JSONArray().put(HEADERS[c]))));
                header.put(c, HEADERS[c]);
            }
        }
        if (repairs.length() > 0) {
            post(token, "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId
                    + "/values:batchUpdate",
                new JSONObject().put("valueInputOption", "USER_ENTERED").put("data", repairs));
        }
    }

    private void writeFullHeaders(String token, String spreadsheetId, String title) throws Exception {
        putValues(token, spreadsheetId, sheetRange(title, "A1:R1"),
            new JSONArray().put(headerRow()));
    }

    private static JSONArray headerRow() {
        JSONArray row = new JSONArray();
        for (String header : HEADERS) row.put(header);
        return row;
    }

    private void addMonthlyFormatRequests(JSONArray requests, int sheetId) throws Exception {
        requests.put(new JSONObject().put("updateSheetProperties", new JSONObject()
            .put("properties", new JSONObject().put("sheetId", sheetId)
                .put("gridProperties", new JSONObject().put("frozenRowCount", 1)))
            .put("fields", "gridProperties.frozenRowCount")));

        JSONObject headerFormat = new JSONObject()
            .put("backgroundColor", new JSONObject().put("red", 0.055).put("green", 0.463).put("blue", 0.353))
            .put("textFormat", new JSONObject().put("bold", true)
                .put("foregroundColor", new JSONObject().put("red", 1).put("green", 1).put("blue", 1)))
            .put("horizontalAlignment", "CENTER").put("verticalAlignment", "MIDDLE");
        requests.put(repeatCellFormat(sheetId, 0, 1, 0, HEADERS.length, headerFormat,
            "userEnteredFormat(backgroundColor,textFormat,horizontalAlignment,verticalAlignment)"));
        requests.put(dimensionRequest(sheetId, "ROWS", 0, 1, 36));
        int[] widths = {155, 90, 120, 145, 220, 135, 110, 160, 260, 220, 120, 160, 220, 120, 150, 150, 180, 180};
        for (int c = 0; c < widths.length; c++) {
            requests.put(dimensionRequest(sheetId, "COLUMNS", c, c + 1, widths[c]));
        }
        requests.put(repeatCellFormat(sheetId, 1, 0, 0, HEADERS.length,
            new JSONObject().put("verticalAlignment", "MIDDLE").put("wrapStrategy", "WRAP"),
            "userEnteredFormat(verticalAlignment,wrapStrategy)"));
    }

    private void applyMonthlyNumberFormats(String token, SpreadsheetState state, SheetInfo info) {
        // Typed table columns (DATE_TIME / CURRENCY) control their own display; this pattern only
        // matters for non-table ranges, so send it once per sheet and format version.
        if (settingsStore.isSheetNumberFormatApplied(state.spreadsheetId, info.title,
                NUMBER_FORMAT_VERSION)) return;
        try {
            JSONObject moneyFormat = new JSONObject().put("type", "CURRENCY")
                .put("pattern", "#,##0\" ₫\"");
            JSONObject dateFormat = new JSONObject().put("type", "DATE_TIME")
                .put("pattern", "dd/MM/yyyy HH:mm:ss");
            JSONArray requests = new JSONArray()
                .put(repeatCellFormat(info.sheetId, 1, 0, COL_TIME, COL_TIME + 1,
                    new JSONObject().put("numberFormat", dateFormat),
                    "userEnteredFormat.numberFormat"));
            for (int column : new int[]{COL_AMOUNT, COL_ADVANCED}) {
                requests.put(repeatCellFormat(info.sheetId, 1, 0, column, column + 1,
                    new JSONObject().put("numberFormat", moneyFormat),
                    "userEnteredFormat.numberFormat"));
            }
            batchUpdate(token, state.spreadsheetId, requests);
            settingsStore.markSheetNumberFormatApplied(state.spreadsheetId, info.title,
                NUMBER_FORMAT_VERSION);
        } catch (Exception e) {
            logError(text(R.string.sync_number_format_failed, info.title), e);
        }
    }

    private static JSONObject repeatCellFormat(int sheetId, int startRow, int endRow,
                                               int startColumn, int endColumn,
                                               JSONObject format, String fields) throws Exception {
        JSONObject range = new JSONObject().put("sheetId", sheetId)
            .put("startRowIndex", startRow).put("startColumnIndex", startColumn)
            .put("endColumnIndex", endColumn);
        if (endRow > startRow) range.put("endRowIndex", endRow);
        return new JSONObject().put("repeatCell", new JSONObject().put("range", range)
            .put("cell", new JSONObject().put("userEnteredFormat", format)).put("fields", fields));
    }

    private static JSONObject dimensionRequest(int sheetId, String dimension,
                                               int start, int end, int pixelSize) throws Exception {
        return new JSONObject().put("updateDimensionProperties", new JSONObject()
            .put("range", new JSONObject().put("sheetId", sheetId)
                .put("dimension", dimension).put("startIndex", start).put("endIndex", end))
            .put("properties", new JSONObject().put("pixelSize", pixelSize))
            .put("fields", "pixelSize"));
    }

    private void seedCategoriesFromPreviousYear(String token, int year, String newSpreadsheetId) {
        String previousId = settingsStore.getSpreadsheetIdForYear(year - 1);
        if (previousId.isEmpty()) return;
        try {
            String range = URLEncoder.encode(sheetRange(CATEGORIES_SHEET, "A:D"), "UTF-8");
            JSONObject response = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
                + previousId + "/values/" + range);
            JSONArray values = response.optJSONArray("values");
            if (values == null) return;
            JSONArray rows = new JSONArray();
            rows.put(categoryHeaderRow());
            for (int i = 1; i < values.length(); i++) {
                JSONArray row = values.optJSONArray(i);
                if (row == null) continue;
                String name = cellText(row, 0, "");
                if (name.isEmpty()) continue;
                String type = CategoryChangePlanner.normalizeType(cellText(row, 1, ""));
                rows.put(new JSONArray().put(name).put(type)
                    .put(cellText(row, 2, "")).put(cellText(row, 3, "")));
            }
            putValues(token, newSpreadsheetId, sheetRange(CATEGORIES_SHEET, "A1:D" + rows.length()), rows);
        } catch (Exception e) {
            logError(text(R.string.sync_seed_categories_failed, year - 1), e);
        }
    }

    public void pushTransactions(String token, List<MoneyTransaction> transactions) throws Exception {
        pushTransactions(token, transactions, null);
    }

    public void pushTransactions(String token, List<MoneyTransaction> transactions,
                                 TransactionPushedCallback pushedCallback) throws Exception {
        Map<String, List<MoneyTransaction>> byMonth = new LinkedHashMap<>();
        for (MoneyTransaction tx : transactions) {
            java.util.Calendar calendar = java.util.Calendar.getInstance();
            calendar.setTimeInMillis(tx.occurredAt);
            String key = calendar.get(java.util.Calendar.YEAR) + "-"
                + (calendar.get(java.util.Calendar.MONTH) + 1);
            List<MoneyTransaction> group = byMonth.get(key);
            if (group == null) {
                group = new ArrayList<>();
                byMonth.put(key, group);
            }
            group.add(tx);
        }

        for (Map.Entry<String, List<MoneyTransaction>> entry : byMonth.entrySet()) {
            String[] parts = entry.getKey().split("-");
            int year = Integer.parseInt(parts[0]);
            int month = Integer.parseInt(parts[1]);
            ensureYearlySpreadsheet(token, year);
            String spreadsheetId = settingsStore.getSpreadsheetIdForYear(year);
            ensureMonthlySheet(token, spreadsheetId, month);
            SpreadsheetState state = getSpreadsheetState(token, spreadsheetId);
            SheetInfo info = state.sheets.get(MONTH_LABELS[month - 1]);
            Map<String, Integer> rowBySyncId = readSyncIdRows(token, spreadsheetId, info.title);

            JSONArray rowsToAppend = new JSONArray();
            JSONArray valuesToAppend = new JSONArray();
            List<MoneyTransaction> appendedTransactions = new ArrayList<>();
            int updated = 0;
            for (MoneyTransaction tx : entry.getValue()) {
                Integer existingRow = rowBySyncId.get(tx.syncId);
                if (existingRow != null && existingRow > 0) {
                    updateSheetRow(token, spreadsheetId, info.title, existingRow, tx);
                    updated++;
                    synchronized (stats) { stats.remotelyUpdated++; }
                    if (pushedCallback != null) pushedCallback.onPushed(tx);
                } else {
                    List<GoogleSheetsUtils.CellValue> cells =
                        GoogleSheetsUtils.buildCellDataRow(tx, state.timeZone);
                    rowsToAppend.put(cellDataRow(cells));
                    valuesToAppend.put(valueRow(cells));
                    appendedTransactions.add(tx);
                }
            }
            if (!appendedTransactions.isEmpty()) {
                if (!info.tableId.isEmpty()) {
                    JSONObject append = new JSONObject().put("sheetId", info.sheetId)
                        .put("tableId", info.tableId).put("rows", rowsToAppend)
                        .put("fields", "userEnteredValue");
                    batchUpdate(token, spreadsheetId,
                        new JSONArray().put(new JSONObject().put("appendCells", append)));
                } else {
                    String range = URLEncoder.encode(sheetRange(info.title, "A:R"), "UTF-8");
                    post(token, "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId
                            + "/values/" + range + ":append"
                            + "?valueInputOption=USER_ENTERED&insertDataOption=INSERT_ROWS",
                        new JSONObject().put("majorDimension", "ROWS").put("values", valuesToAppend));
                }
                synchronized (stats) { stats.appended += appendedTransactions.size(); }
                if (pushedCallback != null) {
                    for (MoneyTransaction tx : appendedTransactions) pushedCallback.onPushed(tx);
                }
            }
            log(text(R.string.sync_transactions_pushed,
                info.title, appendedTransactions.size(), updated));
        }
    }

    /**
     * Pushes only the supplied unsynced, active, top-level parents. Parents absent
     * from the desired-parts map are treated as unsplit and clear their remote parts.
     */
    public void pushSplitTransactions(String token, List<MoneyTransaction> parents,
                                      Map<String, List<MoneyTransaction>> desiredPartsByParent)
            throws Exception {
        pushSplitTransactions(token, parents, desiredPartsByParent, Collections.emptyMap());
    }

    /** splitIdAliases maps an old parent ID to its re-keyed ID so old tab rows are removed. */
    public void pushSplitTransactions(String token, List<MoneyTransaction> parents,
                                      Map<String, List<MoneyTransaction>> desiredPartsByParent,
                                      Map<String, String> splitIdAliases) throws Exception {
        Map<Integer, List<MoneyTransaction>> byYear = new LinkedHashMap<>();
        if (parents != null) {
            for (MoneyTransaction parent : parents) {
                if (parent == null || parent.synced || parent.deleted || parent.isSplitPart()) continue;
                java.util.Calendar calendar = java.util.Calendar.getInstance();
                calendar.setTimeInMillis(parent.occurredAt);
                int year = calendar.get(java.util.Calendar.YEAR);
                byYear.computeIfAbsent(year, ignored -> new ArrayList<>()).add(parent);
            }
        }

        for (Map.Entry<Integer, List<MoneyTransaction>> entry : byYear.entrySet()) {
            int year = entry.getKey();
            ensureYearlySpreadsheet(token, year);
            String spreadsheetId = settingsStore.getSpreadsheetIdForYear(year);
            SpreadsheetState state = getSpreadsheetState(token, spreadsheetId);
            SheetInfo info = ensureSplitSheet(token, state);
            Map<String, List<SplitSheetPlanner.ExistingRow>> existing =
                readSplitIdRows(token, spreadsheetId);
            Map<String, List<MoneyTransaction>> yearDesired = new LinkedHashMap<>();
            for (MoneyTransaction parent : entry.getValue()) {
                List<MoneyTransaction> parts = desiredPartsByParent == null
                    ? null : desiredPartsByParent.get(parent.syncId);
                yearDesired.put(parent.syncId,
                    parts == null ? Collections.<MoneyTransaction>emptyList() : parts);
            }
            if (splitIdAliases != null) {
                for (Map.Entry<String, String> alias : splitIdAliases.entrySet()) {
                    if (yearDesired.containsKey(alias.getValue()) && !yearDesired.containsKey(alias.getKey())) {
                        yearDesired.put(alias.getKey(), Collections.<MoneyTransaction>emptyList());
                    }
                }
            }

            SplitSheetPlanner.Plan plan = SplitSheetPlanner.plan(
                existing, yearDesired, !info.tableId.isEmpty());
            JSONArray requests = new JSONArray();
            for (SplitSheetPlanner.Operation operation : plan.updates) {
                requests.put(updateSplitRowRequest(info, operation, state.timeZone));
            }
            for (SplitSheetPlanner.Operation operation : plan.removals) {
                if (operation.deleteRow) {
                    requests.put(deleteRows(info.sheetId,
                        operation.sheetRowNumber - 1, operation.sheetRowNumber));
                } else {
                    requests.put(updateSplitRowRequest(info, operation, state.timeZone));
                }
            }
            if (requests.length() > 0) batchUpdate(token, spreadsheetId, requests);
            if (!plan.updates.isEmpty()) {
                synchronized (stats) { stats.remotelyUpdated += plan.updates.size(); }
            }

            if (!plan.appends.isEmpty()) {
                JSONArray cellRows = new JSONArray();
                JSONArray valueRows = new JSONArray();
                for (SplitSheetPlanner.Operation operation : plan.appends) {
                    List<GoogleSheetsUtils.CellValue> cells = GoogleSheetsUtils
                        .buildSplitCellDataRow(operation.values, state.timeZone);
                    cellRows.put(cellDataRow(cells));
                    valueRows.put(valueRow(cells));
                }
                if (!info.tableId.isEmpty()) {
                    JSONObject append = new JSONObject().put("sheetId", info.sheetId)
                        .put("tableId", info.tableId).put("rows", cellRows)
                        .put("fields", "userEnteredValue");
                    batchUpdate(token, spreadsheetId,
                        new JSONArray().put(new JSONObject().put("appendCells", append)));
                } else {
                    String range = URLEncoder.encode(sheetRange(SPLIT_SHEET, "A:L"), "UTF-8");
                    post(token, "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId
                            + "/values/" + range + ":append"
                            + "?valueInputOption=USER_ENTERED&insertDataOption=INSERT_ROWS",
                        new JSONObject().put("majorDimension", "ROWS").put("values", valueRows));
                }
                synchronized (stats) { stats.appended += plan.appends.size(); }
            }
            log(text(R.string.sync_split_transactions_pushed, SPLIT_SHEET, year,
                plan.updates.size(), plan.removals.size(), plan.appends.size()));
        }
    }

    private static JSONObject updateSplitRowRequest(SheetInfo info,
                                                     SplitSheetPlanner.Operation operation,
                                                     String timeZone) throws Exception {
        List<GoogleSheetsUtils.CellValue> cells;
        if (operation.type == SplitSheetPlanner.OperationType.REMOVE) {
            cells = new ArrayList<>(SplitSheetPlanner.COLUMN_COUNT);
            for (int c = 0; c < SplitSheetPlanner.COLUMN_COUNT; c++) {
                cells.add(GoogleSheetsUtils.CellValue.text(""));
            }
        } else {
            cells = GoogleSheetsUtils.buildSplitCellDataRow(operation.values, timeZone);
        }
        JSONObject update = new JSONObject()
            .put("range", new JSONObject().put("sheetId", info.sheetId)
                .put("startRowIndex", operation.sheetRowNumber - 1)
                .put("endRowIndex", operation.sheetRowNumber)
                .put("startColumnIndex", 0).put("endColumnIndex", SplitSheetPlanner.COLUMN_COUNT))
            .put("rows", new JSONArray().put(cellDataRow(cells)))
            .put("fields", "userEnteredValue");
        return new JSONObject().put("updateCells", update);
    }

    private Map<String, List<SplitSheetPlanner.ExistingRow>> readSplitIdRows(
            String token, String spreadsheetId) throws Exception {
        String range = URLEncoder.encode(sheetRange(SPLIT_SHEET, "A2:L"), "UTF-8");
        JSONObject response = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
            + spreadsheetId + "/values/" + range + "?majorDimension=ROWS"
            + "&valueRenderOption=UNFORMATTED_VALUE");
        JSONArray values = response.optJSONArray("values");
        List<List<?>> rows = new ArrayList<>();
        if (values != null) {
            for (int r = 0; r < values.length(); r++) {
                JSONArray source = values.optJSONArray(r);
                List<Object> row = new ArrayList<>(
                    Collections.nCopies(SplitSheetPlanner.COLUMN_COUNT, ""));
                for (int c = 0; c < SplitSheetPlanner.COLUMN_COUNT; c++) {
                    Object value = cellValue(source, c);
                    if (value != null) row.set(c, value);
                }
                rows.add(row);
            }
        }
        return SplitSheetPlanner.groupExistingRows(rows, 2);
    }

    /** Parent IDs with at least one invalid row; Repository must leave those local splits intact. */
    public Set<String> getInvalidSplitParentIds(int year) {
        Set<String> invalid = invalidSplitParentsByYear.get(year);
        return invalid == null ? Collections.emptySet() : Collections.unmodifiableSet(invalid);
    }

    /** Reads and parses the current split tab, creating stable IDs for remote-only parts. */
    public List<SplitSyncRow> pullSplitRows(String token, int year) throws Exception {
        List<SplitSyncRow> result = new ArrayList<>();
        Set<String> invalidParents = new java.util.LinkedHashSet<>();
        invalidSplitParentsByYear.put(year, invalidParents);
        String spreadsheetId = settingsStore.getSpreadsheetIdForYear(year);
        if (spreadsheetId.isEmpty()) return result;
        SpreadsheetState state = getSpreadsheetState(token, spreadsheetId);
        if (!state.sheets.containsKey(SPLIT_SHEET)) return result;

        JSONArray values;
        try {
            values = readSplitValues(token, state);
        } catch (IOException e) {
            if (isMissingSheetError(e)) return result;
            throw e;
        }
        JSONArray idWrites = new JSONArray();
        Set<String> seenPartIds = new HashSet<>();
        int generatedIds = 0;
        for (int r = 1; r < values.length(); r++) {
            JSONArray row = values.optJSONArray(r);
            String parentId = cellText(row, SplitSheetPlanner.COL_PARENT_ID, "");
            if (parentId.isEmpty()) continue;
            Long amount = GoogleSheetsUtils.parseVndAmount(
                cellValue(row, SplitSheetPlanner.COL_AMOUNT));
            if (amount == null || amount <= 0) {
                invalidParents.add(parentId);
                synchronized (stats) { stats.errors++; }
                log(text(R.string.sync_invalid_split_row, parentId, r + 1));
                continue;
            }

            String partId = cellText(row, SplitSheetPlanner.COL_PART_ID, "");
            boolean needsId = partId.isEmpty() || seenPartIds.contains(partId);
            if (needsId) {
                String seed = parentId + "|" + cellText(row, SplitSheetPlanner.COL_POSITION, "")
                    + "|" + cellText(row, SplitSheetPlanner.COL_AMOUNT, "") + "|" + (r + 1);
                partId = generatedSplitPartId(seed);
            }
            seenPartIds.add(partId);
            MoneyTransaction part = parseSplitPart(row, parentId, partId, amount);
            result.add(new SplitSyncRow(part, r + 1, needsId));
            if (needsId) {
                idWrites.put(new JSONObject()
                    .put("range", sheetRange(SPLIT_SHEET, "G" + (r + 1)))
                    .put("majorDimension", "ROWS")
                    .put("values", new JSONArray().put(new JSONArray().put(partId))));
                generatedIds++;
            }
        }
        if (!invalidParents.isEmpty()) {
            final Set<String> skipped = invalidParents;
            result.removeIf(row -> skipped.contains(row.transaction.parentSyncId));
            android.util.Log.w(LOG_TAG,
                text(R.string.sync_invalid_splits_skipped, skipped));
        }
        if (idWrites.length() > 0) {
            post(token, "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId
                    + "/values:batchUpdate",
                new JSONObject().put("valueInputOption", "USER_ENTERED").put("data", idWrites));
            synchronized (stats) { stats.syncIdsWritten += generatedIds; }
        }
        synchronized (stats) { stats.pulled += result.size(); }
        log(text(R.string.sync_split_parts_read, SPLIT_SHEET, result.size()));
        return result;
    }

    private static MoneyTransaction parseSplitPart(JSONArray row,
                                                   String parentId, String partId, long amount) {
        // Parent type/time are authoritative; malformed child cells must not discard the split.
        Long sheetPosition = GoogleSheetsUtils.parseVndAmount(
            cellValue(row, SplitSheetPlanner.COL_POSITION));
        MoneyTransaction part = new MoneyTransaction();
        part.syncId = partId;
        part.parentSyncId = parentId;
        part.occurredAt = 0;
        part.type = null;
        part.amount = amount;
        part.category = cellText(row, SplitSheetPlanner.COL_CATEGORY, "Chưa phân loại");
        if (part.category.isEmpty()) part.category = "Chưa phân loại";
        part.note = cellText(row, SplitSheetPlanner.COL_NOTE, "");
        part.splitPosition = sheetPosition == null ? 0
            : (int) Math.max(0, Math.min(Integer.MAX_VALUE, sheetPosition - 1));
        part.advancedAmount = GoogleSheetsUtils.parseAdvancedAmount(
            cellValue(row, SplitSheetPlanner.COL_ADVANCE), amount);
        part.debtParty = cellText(row, SplitSheetPlanner.COL_DEBT_PARTY, "");
        part.reimbursementForSyncId = cellText(
            row, SplitSheetPlanner.COL_REIMBURSEMENT_FOR, "");
        part.debtKind = cellText(
            row, SplitSheetPlanner.COL_DEBT_KIND, MoneyTransaction.DEBT_KIND_NONE);
        part.parser = "split";
        part.fingerprint = "split:" + partId;
        part.synced = true;
        return part;
    }

    private static String generatedSplitPartId(String seed) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                .digest(seed.getBytes(StandardCharsets.UTF_8));
            StringBuilder id = new StringBuilder("part-");
            for (byte value : hash) id.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            return id.toString();
        } catch (Exception e) {
            return "part-" + Integer.toHexString(seed.hashCode());
        }
    }

    private static JSONObject cellDataRow(List<GoogleSheetsUtils.CellValue> cells) throws Exception {
        JSONArray values = new JSONArray();
        for (GoogleSheetsUtils.CellValue cell : cells) {
            JSONObject value = cell.number ? new JSONObject().put("numberValue", cell.numberValue)
                : new JSONObject().put("stringValue", cell.stringValue);
            values.put(new JSONObject().put("userEnteredValue", value));
        }
        return new JSONObject().put("values", values);
    }

    private static JSONArray valueRow(List<GoogleSheetsUtils.CellValue> cells) {
        JSONArray row = new JSONArray();
        for (GoogleSheetsUtils.CellValue cell : cells) {
            row.put(cell.number ? cell.numberValue : cell.stringValue);
        }
        return row;
    }

    private Map<String, Integer> readSyncIdRows(String token, String spreadsheetId,
                                                String sheetName) throws Exception {
        Map<String, Integer> rows = new HashMap<>();
        String range = URLEncoder.encode(sheetRange(sheetName, "J:J"), "UTF-8");
        JSONObject response = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
            + spreadsheetId + "/values/" + range + "?valueRenderOption=UNFORMATTED_VALUE");
        JSONArray values = response.optJSONArray("values");
        if (values == null) return rows;
        for (int i = 1; i < values.length(); i++) {
            JSONArray row = values.optJSONArray(i);
            String syncId = cellText(row, 0, "");
            if (!syncId.isEmpty() && !rows.containsKey(syncId)) rows.put(syncId, i + 1);
        }
        return rows;
    }

    public void updateSheetRow(String token, String spreadsheetId, String sheetName,
                               int rowIndex, MoneyTransaction tx) throws Exception {
        SpreadsheetState state = getSpreadsheetState(token, spreadsheetId);
        SheetInfo info = state.sheets.get(sheetName);
        if (info == null) {
            throw new IOException(text(R.string.sync_sheet_not_found, sheetName));
        }
        List<GoogleSheetsUtils.CellValue> cells = GoogleSheetsUtils.buildCellDataRow(tx, state.timeZone);
        JSONObject update = new JSONObject()
            .put("range", new JSONObject().put("sheetId", info.sheetId)
                .put("startRowIndex", rowIndex - 1).put("endRowIndex", rowIndex)
                .put("startColumnIndex", 0).put("endColumnIndex", HEADERS.length))
            .put("rows", new JSONArray().put(cellDataRow(cells)))
            .put("fields", "userEnteredValue");
        batchUpdate(token, spreadsheetId,
            new JSONArray().put(new JSONObject().put("updateCells", update)));
    }

    public List<SheetRow> pullTransactions(String token, int year) throws Exception {
        String spreadsheetId = settingsStore.getSpreadsheetIdForYear(year);
        if (spreadsheetId.isEmpty()) return new ArrayList<>();
        SpreadsheetState state = getSpreadsheetState(token, spreadsheetId);
        List<SheetRow> result = new ArrayList<>();
        int skipped = 0;
        for (String monthLabel : MONTH_LABELS) {
            SheetInfo info = state.sheets.get(monthLabel);
            if (info == null) continue;
            try {
                JSONArray values = readMonthValues(token, state, monthLabel);
                boolean force = monthLabel.equals(MONTH_LABELS[java.util.Calendar.getInstance()
                    .get(java.util.Calendar.MONTH)]) && year == java.util.Calendar.getInstance()
                    .get(java.util.Calendar.YEAR);
                values = normalizeMonth(token, state, info, values, force);
                int monthRows = 0;
                for (int r = 1; r < values.length(); r++) {
                    JSONArray row = values.optJSONArray(r);
                    if (row == null || isEmptyRow(row)) continue;
                    String rawSyncId = cellText(row, COL_SYNCID, "");
                    try {
                        SheetRow sheetRow = parseSheetRow(row, state.timeZone);
                        if (sheetRow == null) continue;
                        sheetRow.monthLabel = monthLabel;
                        sheetRow.sheetRowIndex = r + 1;
                        sheetRow.needsIdUpdate = rawSyncId.isEmpty();
                        result.add(sheetRow);
                        monthRows++;
                    } catch (SheetRowParseException e) {
                        skipped++;
                        synchronized (stats) { stats.errors++; }
                        String rowLocation = monthLabel + "!" + (r + 1);
                        android.util.Log.w(LOG_TAG, text(R.string.sync_row_skipped, rowLocation), e);
                        log(text(R.string.sync_row_skipped_detail, rowLocation, e.getMessage()));
                    }
                }
                synchronized (stats) { stats.pulled += monthRows; }
                log(text(R.string.sync_transactions_read, monthLabel, monthRows));
            } catch (IOException e) {
                if (isMissingSheetError(e)) continue;
                throw e;
            }
        }
        if (skipped > 0) log(text(R.string.sync_invalid_rows_skipped, skipped));
        return result;
    }

    public void writeBackSyncIds(String token, int year, List<SheetRow> rows) throws Exception {
        String spreadsheetId = settingsStore.getSpreadsheetIdForYear(year);
        if (spreadsheetId.isEmpty()) return;
        for (SheetRow row : rows) {
            if (!row.needsIdUpdate || row.monthLabel == null) continue;
            putValues(token, spreadsheetId, sheetRange(row.monthLabel, "J" + row.sheetRowIndex),
                new JSONArray().put(new JSONArray().put(row.syncId)));
            synchronized (stats) { stats.syncIdsWritten++; }
        }
    }

    public List<String[]> pullCategories(String token, int year) throws Exception {
        String spreadsheetId = settingsStore.getSpreadsheetIdForYear(year);
        if (spreadsheetId.isEmpty()) return new ArrayList<>();
        List<String[]> result = new ArrayList<>();
        try {
            String range = URLEncoder.encode(sheetRange(CATEGORIES_SHEET, "A:D"), "UTF-8");
            JSONObject response = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
                + spreadsheetId + "/values/" + range);
            JSONArray values = response.optJSONArray("values");
            if (values == null) return result;
            for (int i = 1; i < values.length(); i++) {
                JSONArray row = values.optJSONArray(i);
                if (row == null) continue;
                String name = cellText(row, 0, "");
                if (name.isEmpty()) continue;
                String type = CategoryChangePlanner.normalizeType(cellText(row, 1, ""));
                result.add(new String[]{name, type, cellText(row, 2, ""), cellText(row, 3, "")});
            }
        } catch (IOException e) {
            if (!isMissingSheetError(e)) throw e;
        }
        return result;
    }

    public void pushCategories(String token, List<Category> categories) throws Exception {
        int currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        for (int year = currentYear; year <= currentYear + 1; year++) {
            String spreadsheetId = settingsStore.getSpreadsheetIdForYear(year);
            if (spreadsheetId.isEmpty()) continue;
            try {
                pushCategoriesToSpreadsheet(token, categories, spreadsheetId);
            } catch (Exception e) {
                logError(text(R.string.sync_push_categories_failed, year), e);
            }
        }
    }

    public void pushCategoriesToSpreadsheet(String token, List<Category> categories,
                                            String spreadsheetId) throws Exception {
        String range = URLEncoder.encode(sheetRange(CATEGORIES_SHEET, "A:D"), "UTF-8");
        JSONObject before = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
            + spreadsheetId + "/values/" + range + "?majorDimension=ROWS");
        JSONArray oldValues = before.optJSONArray("values");
        int oldRowCount = oldValues == null ? 0 : oldValues.length();

        JSONArray rows = new JSONArray();
        rows.put(categoryHeaderRow());
        for (Category category : categories) {
            rows.put(new JSONArray().put(category.name).put(category.typeStr)
                .put(CategoryVisuals.iconKeyFor(category.emoji, category.name)).put(category.color));
        }
        int newRowCount = rows.length();
        putValues(token, spreadsheetId, sheetRange(CATEGORIES_SHEET, "A1:D" + newRowCount), rows);
        if (oldRowCount > newRowCount) {
            String clearRange = URLEncoder.encode(sheetRange(CATEGORIES_SHEET,
                "A" + (newRowCount + 1) + ":D" + oldRowCount), "UTF-8");
            post(token, "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId
                + "/values/" + clearRange + ":clear", new JSONObject());
        }
        log(text(oldRowCount > newRowCount
            ? R.string.sync_categories_updated_cleared : R.string.sync_categories_updated,
            newRowCount));
    }

    /**
     * Rebuilds the app-owned v2 mirror tabs. Existing legacy tabs are deliberately untouched.
     * A failure in one mirror is logged without preventing the other mirrors from updating.
     */
    public void pushModelV2(String token, int year, ModelV2Snapshot snapshot,
                            FinanceCalculatorV2 calculator) throws Exception {
        String spreadsheetId = requireModelV2SpreadsheetId(year);
        SpreadsheetState state = getSpreadsheetState(token, spreadsheetId);
        Map<String, List<List<Object>>> plan = ModelV2SheetPlanner.plan(
            year, snapshot, calculator, java.time.ZoneId.of(state.timeZone));
        String[] tabs = {ModelV2SheetPlanner.TAB_PEOPLE, ModelV2SheetPlanner.TAB_BILLS,
            ModelV2SheetPlanner.TAB_DEBTS, ModelV2SheetPlanner.TAB_PAYMENTS};
        for (String tab : tabs) {
            try {
                pushModelV2Tab(token, state, tab, plan.get(tab));
            } catch (Exception e) {
                logError("Model v2 - " + tab + ": cập nhật thất bại", e);
            }
        }
    }

    /** Copies the complete yearly source file before the first v2 mirror push. */
    public String backupSpreadsheet(String token, int year) throws Exception {
        String spreadsheetId = requireModelV2SpreadsheetId(year);
        JSONObject source = get(token, "https://www.googleapis.com/drive/v3/files/"
            + spreadsheetId + "?fields=id,parents,trashed");
        if (source.optBoolean("trashed", false)) throw new IOException("trashed");
        JSONObject metadata = new JSONObject().put("name", "Backup trước v2 - FinMana " + year);
        JSONArray parents = source.optJSONArray("parents");
        if (parents != null) metadata.put("parents", parents);
        JSONObject copy = post(token, "https://www.googleapis.com/drive/v3/files/"
            + spreadsheetId + "/copy?fields=id", metadata);
        String copyId = copy.getString("id");
        log("Model v2: đã tạo bản sao lưu FinMana " + year + " (" + copyId + ")");
        return copyId;
    }

    private String requireModelV2SpreadsheetId(int year) throws IOException {
        String spreadsheetId = settingsStore.getSpreadsheetIdForYear(year);
        if (spreadsheetId.isEmpty()) {
            throw new IOException(text(R.string.sync_sheet_not_found, "FinMana " + year));
        }
        return spreadsheetId;
    }

    /** One values update and one structural batchUpdate per tab, including surplus-row cleanup. */
    private void pushModelV2Tab(String token, SpreadsheetState state, String tab,
                                List<List<Object>> dataRows) throws Exception {
        SheetInfo info = state.sheets.get(tab);
        if (info == null) info = createSheet(token, state, tab);
        List<String> headers = ModelV2SheetPlanner.headers(tab);
        int width = headers.size();
        String lastColumn = columnName(width);
        String range = URLEncoder.encode(sheetRange(tab, "A1:" + lastColumn), "UTF-8");
        JSONObject before = get(token, "https://sheets.googleapis.com/v4/spreadsheets/"
            + state.spreadsheetId + "/values/" + range + "?majorDimension=ROWS");
        JSONArray oldValues = before.optJSONArray("values");
        int oldRowCount = oldValues == null ? 0 : oldValues.length();

        JSONArray rows = new JSONArray().put(headerRow(headers));
        if (dataRows != null) {
            for (List<Object> dataRow : dataRows) {
                JSONArray row = new JSONArray();
                for (int c = 0; c < width; c++) {
                    Object value = dataRow != null && c < dataRow.size() ? dataRow.get(c) : "";
                    row.put(value == null ? "" : value);
                }
                rows.put(row);
            }
        }
        int targetRowCount = rows.length();
        int writeRowCount = Math.max(targetRowCount, oldRowCount);
        while (rows.length() < writeRowCount) {
            JSONArray blank = new JSONArray();
            for (int c = 0; c < width; c++) blank.put("");
            rows.put(blank);
        }
        putValues(token, state.spreadsheetId,
            sheetRange(tab, "A1:" + lastColumn + writeRowCount), rows, "RAW");

        int tableEndRow = Math.max(2, targetRowCount);
        JSONObject desiredRange = modelV2GridRange(info.sheetId, tableEndRow, width);
        JSONObject table = standardModelV2Table(info, tab, desiredRange, !info.tableId.isEmpty());
        JSONArray requests = new JSONArray();
        addModelV2FormatRequests(requests, info.sheetId, tab, width);
        if (info.tableId.isEmpty()) {
            requests.put(new JSONObject().put("addTable", new JSONObject().put("table", table)));
        } else {
            requests.put(new JSONObject().put("updateTable", new JSONObject()
                .put("table", table).put("fields", "range,columnProperties")));
        }
        // Keep this after add/updateTable: native typed columns otherwise replace cell formats.
        JSONObject moneyFormat = new JSONObject().put("type", "NUMBER").put("pattern", "#,##0");
        for (int column : modelV2MoneyColumns(tab)) {
            requests.put(repeatCellFormat(info.sheetId, 1, 0, column, column + 1,
                new JSONObject().put("numberFormat", moneyFormat),
                "userEnteredFormat.numberFormat"));
        }
        JSONObject response = batchUpdate(token, state.spreadsheetId, requests);
        if (info.tableId.isEmpty()) applyAddedModelV2Table(info, response);
        else {
            info.tableRange = desiredRange;
            info.columnProperties = table.getJSONArray("columnProperties");
        }
        synchronized (stats) { stats.sheetsNormalized++; }
        log("Model v2 - " + tab + ": " + dataRowsSize(dataRows) + " dòng, bảng A1:"
            + lastColumn + tableEndRow + ", xóa " + Math.max(0, oldRowCount - targetRowCount)
            + " dòng dư");
    }

    private static int dataRowsSize(List<List<Object>> rows) {
        return rows == null ? 0 : rows.size();
    }

    private static JSONArray headerRow(List<String> headers) {
        JSONArray row = new JSONArray();
        for (String header : headers) row.put(header);
        return row;
    }

    private static JSONObject modelV2GridRange(int sheetId, int endRow, int width) throws Exception {
        return new JSONObject().put("sheetId", sheetId)
            .put("startRowIndex", 0).put("endRowIndex", endRow)
            .put("startColumnIndex", 0).put("endColumnIndex", width);
    }

    private static String modelV2TableName(String tab) {
        if (ModelV2SheetPlanner.TAB_PEOPLE.equals(tab)) return "Nguoi";
        if (ModelV2SheetPlanner.TAB_BILLS.equals(tab)) return "ChiaBill";
        if (ModelV2SheetPlanner.TAB_DEBTS.equals(tab)) return "CongNo";
        return "ThanhToanNo";
    }

    private static int[] modelV2MoneyColumns(String tab) {
        if (ModelV2SheetPlanner.TAB_PEOPLE.equals(tab)) return new int[]{4, 5};
        if (ModelV2SheetPlanner.TAB_BILLS.equals(tab)) return new int[]{4};
        if (ModelV2SheetPlanner.TAB_DEBTS.equals(tab)) return new int[]{6, 7, 8};
        return new int[]{4};
    }

    private static JSONObject standardModelV2Table(SheetInfo info, String tab, JSONObject range,
                                                    boolean includeId) throws Exception {
        List<String> headers = ModelV2SheetPlanner.headers(tab);
        String name = info.tableName.isEmpty() ? modelV2TableName(tab) : info.tableName;
        JSONObject table = new JSONObject().put("name", name).put("range", range);
        if (includeId) table.put("tableId", info.tableId);
        JSONArray columns = new JSONArray();
        Set<Integer> moneyColumns = new HashSet<>();
        for (int column : modelV2MoneyColumns(tab)) moneyColumns.add(column);
        for (int c = 0; c < headers.size(); c++) {
            // Dates are planner-formatted text. CURRENCY gives numeric amounts native table cells;
            // their exact #,##0 display format is applied after every table write.
            columns.put(new JSONObject().put("columnIndex", c)
                .put("columnName", headers.get(c))
                .put("columnType", moneyColumns.contains(c) ? "CURRENCY" : "TEXT"));
        }
        table.put("columnProperties", columns);
        return table;
    }

    private void addModelV2FormatRequests(JSONArray requests, int sheetId,
                                          String tab, int width) throws Exception {
        requests.put(new JSONObject().put("updateSheetProperties", new JSONObject()
            .put("properties", new JSONObject().put("sheetId", sheetId)
                .put("gridProperties", new JSONObject().put("frozenRowCount", 1)))
            .put("fields", "gridProperties.frozenRowCount")));
        JSONObject headerFormat = new JSONObject()
            .put("backgroundColor", new JSONObject().put("red", 0.356).put("green", 0.329)
                .put("blue", 0.659))
            .put("textFormat", new JSONObject().put("bold", true)
                .put("foregroundColor", new JSONObject().put("red", 1).put("green", 1)
                    .put("blue", 1)))
            .put("horizontalAlignment", "CENTER").put("verticalAlignment", "MIDDLE");
        requests.put(repeatCellFormat(sheetId, 0, 1, 0, width, headerFormat,
            "userEnteredFormat(backgroundColor,textFormat,horizontalAlignment,verticalAlignment)"));
        requests.put(dimensionRequest(sheetId, "ROWS", 0, 1, 36));
        int[] widths;
        if (ModelV2SheetPlanner.TAB_PEOPLE.equals(tab)) {
            widths = new int[]{220, 220, 320, 110, 160, 160};
        } else if (ModelV2SheetPlanner.TAB_BILLS.equals(tab)) {
            widths = new int[]{220, 220, 260, 140, 160};
        } else if (ModelV2SheetPlanner.TAB_DEBTS.equals(tab)) {
            widths = new int[]{220, 155, 180, 220, 140, 140, 140, 140, 140, 160, 220, 220, 260};
        } else {
            widths = new int[]{260, 155, 260, 180, 140, 220, 260};
        }
        for (int c = 0; c < widths.length; c++) {
            requests.put(dimensionRequest(sheetId, "COLUMNS", c, c + 1, widths[c]));
        }
        requests.put(repeatCellFormat(sheetId, 1, 0, 0, width,
            new JSONObject().put("verticalAlignment", "MIDDLE").put("wrapStrategy", "WRAP"),
            "userEnteredFormat(verticalAlignment,wrapStrategy)"));
    }

    private void applyAddedModelV2Table(SheetInfo info, JSONObject response) throws Exception {
        JSONArray replies = response.optJSONArray("replies");
        if (replies != null) {
            for (int i = 0; i < replies.length(); i++) {
                JSONObject addTable = replies.getJSONObject(i).optJSONObject("addTable");
                if (addTable == null) continue;
                info.readTable(addTable.getJSONObject("table"));
                if (!info.tableId.isEmpty()) return;
            }
        }
        throw new IOException(text(R.string.sync_add_table_missing_id));
    }

    public void pushHelper(String token, List<Category> categories,
                           List<MoneyTransaction> transactions) throws Exception {
        int year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        String spreadsheetId = settingsStore.getSpreadsheetIdForYear(year);
        if (spreadsheetId.isEmpty()) return;
        Set<String> accounts = new java.util.TreeSet<>();
        Set<String> debtParties = new java.util.TreeSet<>();
        for (MoneyTransaction tx : transactions) {
            if (!tx.accountFrom.trim().isEmpty()) accounts.add(tx.accountFrom.trim());
            if (!tx.accountTo.trim().isEmpty()) accounts.add(tx.accountTo.trim());
            if (!tx.debtParty.trim().isEmpty()) debtParties.add(tx.debtParty.trim());
        }
        String[] purposes = {"Thu/chi thông thường", "Ứng hộ / chia bill", "Tiền hoàn ứng",
            "Chuyển khoản nội bộ", "Tách khoản"};
        int rowCount = Math.max(Math.max(categories.size(), purposes.length),
            Math.max(accounts.size(), debtParties.size()));
        JSONArray rows = new JSONArray();
        rows.put(new JSONArray().put("Danh mục").put("Loại").put("")
            .put("Phân loại nghiệp vụ").put("").put("Tài khoản").put("").put("Nguồn nợ"));
        List<String> accountList = new ArrayList<>(accounts);
        List<String> partyList = new ArrayList<>(debtParties);
        for (int i = 0; i < rowCount; i++) {
            rows.put(new JSONArray()
                .put(i < categories.size() ? categories.get(i).name : "")
                .put(i < categories.size() ? categories.get(i).typeStr : "")
                .put("")
                .put(i < purposes.length ? purposes[i] : "")
                .put("")
                .put(i < accountList.size() ? accountList.get(i) : "")
                .put("")
                .put(i < partyList.size() ? partyList.get(i) : ""));
        }
        String range = URLEncoder.encode(sheetRange(HELPER_SHEET, "A:H"), "UTF-8");
        post(token, "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId
            + "/values/" + range + ":clear", new JSONObject());
        putValues(token, spreadsheetId, sheetRange(HELPER_SHEET, "A1:H" + rows.length()), rows);
    }

    private static final class SheetRowParseException extends Exception {
        SheetRowParseException(String message) { super(message); }
    }

    private SheetRow parseSheetRow(JSONArray row, String timeZone) throws SheetRowParseException {
        Long amount = GoogleSheetsUtils.parseVndAmount(cellValue(row, COL_AMOUNT));
        if (amount != null && amount == 0) {
            throw new SheetRowParseException(text(R.string.sync_parse_zero_amount));
        }
        if (amount == null || amount < 0) {
            throw new SheetRowParseException(text(R.string.sync_parse_invalid_amount));
        }
        String typeText = cellText(row, COL_TYPE, "");
        TransactionType type;
        try {
            type = TransactionType.valueOf(typeText.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            throw new SheetRowParseException(text(R.string.sync_parse_invalid_type, typeText));
        }

        Object rawTime = cellValue(row, COL_TIME);
        Long occurredAt = GoogleSheetsUtils.numberAsDateMillis(rawTime, timeZone);
        if (occurredAt == null) occurredAt = parseLegacyDate(cellText(row, COL_TIME, ""), timeZone);
        if (occurredAt == null) {
            throw new SheetRowParseException(text(R.string.sync_parse_invalid_time));
        }

        long advanced = 0;
        Long parsedAdvanced = GoogleSheetsUtils.parseVndAmount(cellValue(row, COL_ADVANCED));
        if (parsedAdvanced != null) advanced = Math.max(0, Math.min(parsedAdvanced, amount));
        String internal = cellText(row, COL_INTERNAL, "");
        String purpose = cellText(row, COL_PURPOSE, "");
        boolean split = "Tách khoản".equalsIgnoreCase(purpose)
            || MoneyTransaction.SPLIT_CATEGORY.equals(cellText(row, COL_CATEGORY, ""));
        boolean internalTransfer = "YES".equalsIgnoreCase(internal)
            || "TRUE".equalsIgnoreCase(internal) || "1".equals(internal)
            || "Chuyển khoản nội bộ".equalsIgnoreCase(purpose);
        String syncId = cellText(row, COL_SYNCID, "");
        if (syncId.isEmpty()) syncId = generatedSyncId(occurredAt, type, amount, cellText(row, COL_PACKAGE, ""));

        String category = cellText(row, COL_CATEGORY, "Chưa phân loại");
        return new SheetRow(syncId, occurredAt, type, amount, category,
            cellText(row, COL_NOTE, ""), cellText(row, COL_SOURCE, ""),
            cellText(row, COL_PARSER, ""), cellText(row, COL_PACKAGE, ""),
            cellText(row, COL_RAW, ""), advanced, cellText(row, COL_DEBT_PARTY, ""),
            cellText(row, COL_REIMBURSEMENT_FOR, ""), internalTransfer,
            cellText(row, COL_ACCOUNT_FROM, ""), cellText(row, COL_ACCOUNT_TO, ""),
            cellText(row, COL_DEBT_KIND, MoneyTransaction.DEBT_KIND_NONE), split);
    }

    private static Long parseLegacyDate(String text, String timeZone) {
        if (text.isEmpty()) return null;
        String[] formats = {"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd", "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy H:mm:ss"};
        for (String format : formats) {
            try {
                SimpleDateFormat parser = new SimpleDateFormat(format, Locale.getDefault());
                parser.setLenient(false);
                parser.setTimeZone(TimeZone.getTimeZone(timeZone));
                return parser.parse(text).getTime();
            } catch (Exception ignored) {}
        }
        return null;
    }

    private static String generatedSyncId(long occurredAt, TransactionType type,
                                          long amount, String packageName) {
        String seed = occurredAt + "|" + type.name() + "|" + amount + "|" + packageName;
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                .digest(seed.getBytes(StandardCharsets.UTF_8));
            StringBuilder id = new StringBuilder("sheet-");
            for (int i = 0; i < 8; i++) id.append(String.format(Locale.ROOT, "%02x", hash[i]));
            return id.toString();
        } catch (Exception e) {
            return "sheet-" + seed.hashCode();
        }
    }

    private static Object cellValue(JSONArray row, int column) {
        if (row == null || column >= row.length()) return null;
        Object value = row.opt(column);
        return value == JSONObject.NULL ? null : value;
    }

    private static String cellText(JSONArray row, int column, String defaultValue) {
        Object value = cellValue(row, column);
        return value == null ? defaultValue : value.toString().trim();
    }

    private static String columnName(int oneBasedColumn) {
        StringBuilder name = new StringBuilder();
        int value = oneBasedColumn;
        while (value > 0) {
            value--;
            name.insert(0, (char) ('A' + value % 26));
            value /= 26;
        }
        return name.toString();
    }

    private void renameDefaultSheet(String token, String spreadsheetId, String newName) throws Exception {
        batchUpdate(token, spreadsheetId, new JSONArray().put(new JSONObject()
            .put("updateSheetProperties", new JSONObject()
                .put("properties", new JSONObject().put("sheetId", 0).put("title", newName))
                .put("fields", "title"))));
    }

    private String createDriveFile(String token, JSONObject metadata) throws Exception {
        JSONObject result = post(token, "https://www.googleapis.com/drive/v3/files?fields=id", metadata);
        return result.getString("id");
    }

    private void putValues(String token, String spreadsheetId, String rangeValue,
                           JSONArray values) throws Exception {
        putValues(token, spreadsheetId, rangeValue, values, "USER_ENTERED");
    }

    private void putValues(String token, String spreadsheetId, String rangeValue,
                           JSONArray values, String valueInputOption) throws Exception {
        String range = URLEncoder.encode(rangeValue, "UTF-8");
        JSONObject body = new JSONObject().put("range", rangeValue)
            .put("majorDimension", "ROWS").put("values", values);
        request(token, new Request.Builder()
            .url("https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId
                + "/values/" + range + "?valueInputOption=" + valueInputOption)
            .put(RequestBody.create(body.toString(), JSON_MT)));
    }

    private JSONObject batchUpdate(String token, String spreadsheetId, JSONArray requests) throws Exception {
        return post(token, "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId
            + ":batchUpdate", new JSONObject().put("requests", requests));
    }

    private JSONObject post(String token, String url, JSONObject body) throws Exception {
        return request(token, new Request.Builder().url(url)
            .post(RequestBody.create(body.toString(), JSON_MT)));
    }

    private JSONObject get(String token, String url) throws Exception {
        return request(token, new Request.Builder().url(url).get());
    }

    private JSONObject request(String token, Request.Builder builder) throws Exception {
        int maxRetries = 5;
        for (int attempt = 0; ; attempt++) {
            Request request = builder.header("Authorization", "Bearer " + token).build();
            String url = request.url().toString();
            android.util.Log.d("FinMana-API",
                text(R.string.sync_api_request, request.method(), url));
            try (Response response = client.newCall(request).execute()) {
                String body = response.body() != null ? response.body().string() : "";
                if (response.code() == 429 && attempt < maxRetries) {
                    long wait = 60_000;
                    String retryAfter = response.header("Retry-After");
                    if (retryAfter != null) {
                        try {
                            wait = Math.max(1000, Long.parseLong(retryAfter.trim()) * 1000);
                        } catch (NumberFormatException ignored) {}
                    }
                    android.util.Log.w("FinMana-API",
                        text(R.string.sync_api_rate_limited, attempt + 1, wait));
                    Thread.sleep(wait);
                    continue;
                }
                if (!response.isSuccessful()) {
                    android.util.Log.e("FinMana-API",
                        text(R.string.sync_api_http_error, response.code(), url, body));
                    throw new IOException("Google API HTTP " + response.code() + ": " + body);
                }
                return body.isEmpty() ? new JSONObject() : new JSONObject(body);
            }
        }
    }

    public static class SheetRow {
        public final String syncId;
        public final long occurredAt;
        public final TransactionType type;
        public final long amount;
        public final String category;
        public final String note;
        public final String sourceName;
        public final String parser;
        public final String sourcePackage;
        public final String rawNotification;
        public final long advancedAmount;
        public final String debtParty;
        public final String reimbursementForSyncId;
        public final String debtKind;
        public final boolean internalTransfer;
        public final String accountFrom;
        public final String accountTo;
        /** True when category or purpose column Q explicitly marks this month row as split. */
        public final boolean split;
        public String monthLabel;
        public int sheetRowIndex;
        public boolean needsIdUpdate;

        public SheetRow(String syncId, long occurredAt, TransactionType type, long amount,
                        String category, String note, String sourceName,
                        String parser, String sourcePackage, String rawNotification,
                        long advancedAmount, String debtParty, String reimbursementForSyncId,
                        boolean internalTransfer, String accountFrom, String accountTo) {
            this(syncId, occurredAt, type, amount, category, note, sourceName, parser,
                sourcePackage, rawNotification, advancedAmount, debtParty, reimbursementForSyncId,
                internalTransfer, accountFrom, accountTo,
                MoneyTransaction.SPLIT_CATEGORY.equals(category));
        }

        public SheetRow(String syncId, long occurredAt, TransactionType type, long amount,
                        String category, String note, String sourceName,
                        String parser, String sourcePackage, String rawNotification,
                        long advancedAmount, String debtParty, String reimbursementForSyncId,
                        boolean internalTransfer, String accountFrom, String accountTo,
                        boolean split) {
            this(syncId, occurredAt, type, amount, category, note, sourceName, parser,
                sourcePackage, rawNotification, advancedAmount, debtParty, reimbursementForSyncId,
                internalTransfer, accountFrom, accountTo, MoneyTransaction.DEBT_KIND_NONE, split);
        }

        public SheetRow(String syncId, long occurredAt, TransactionType type, long amount,
                        String category, String note, String sourceName,
                        String parser, String sourcePackage, String rawNotification,
                        long advancedAmount, String debtParty, String reimbursementForSyncId,
                        boolean internalTransfer, String accountFrom, String accountTo,
                        String debtKind, boolean split) {
            this.syncId = syncId;
            this.occurredAt = occurredAt;
            this.type = type;
            this.amount = amount;
            this.category = category;
            this.note = note;
            this.sourceName = sourceName;
            this.parser = parser;
            this.sourcePackage = sourcePackage;
            this.rawNotification = rawNotification;
            this.advancedAmount = advancedAmount;
            this.debtParty = debtParty;
            this.reimbursementForSyncId = reimbursementForSyncId;
            this.debtKind = debtKind;
            this.internalTransfer = internalTransfer;
            this.accountFrom = accountFrom;
            this.accountTo = accountTo;
            this.split = split;
        }
    }
}
