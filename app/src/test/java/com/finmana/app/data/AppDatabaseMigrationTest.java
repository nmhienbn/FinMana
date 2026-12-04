package com.finmana.app.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppDatabaseMigrationTest {
    @Test
    public void migration7To8AddsNullableCompatibleDebtKindColumn() {
        assertNotNull(AppDatabase.MIGRATION_7_8);
        assertEquals(7, AppDatabase.MIGRATION_7_8.startVersion);
        assertEquals(8, AppDatabase.MIGRATION_7_8.endVersion);
        assertEquals("ALTER TABLE transactions ADD COLUMN debtKind TEXT NOT NULL DEFAULT ''",
            AppDatabase.MIGRATION_7_8_SQL);
    }

    @Test
    public void migration8To9AddsVisualsDeduplicatesNamesThenMakesCategoriesUniversal() {
        assertNotNull(AppDatabase.MIGRATION_8_9);
        assertEquals(8, AppDatabase.MIGRATION_8_9.startVersion);
        assertEquals(9, AppDatabase.MIGRATION_8_9.endVersion);
        assertEquals(4, AppDatabase.MIGRATION_8_9_SQL.length);
        assertEquals("ALTER TABLE categories ADD COLUMN emoji TEXT NOT NULL DEFAULT ''",
            AppDatabase.MIGRATION_8_9_SQL[0]);
        assertEquals("ALTER TABLE categories ADD COLUMN color TEXT NOT NULL DEFAULT ''",
            AppDatabase.MIGRATION_8_9_SQL[1]);
        assertEquals("DELETE FROM categories WHERE id NOT IN "
                + "(SELECT MIN(id) FROM categories GROUP BY name)",
            AppDatabase.MIGRATION_8_9_SQL[2]);
        assertEquals("UPDATE categories SET typeStr = 'ALL'",
            AppDatabase.MIGRATION_8_9_SQL[3]);
    }

    @Test
    public void migration10To11AddsDerivedRefundedAmountColumn() {
        assertNotNull(AppDatabase.MIGRATION_10_11);
        assertEquals(10, AppDatabase.MIGRATION_10_11.startVersion);
        assertEquals(11, AppDatabase.MIGRATION_10_11.endVersion);
        assertEquals(1, AppDatabase.MIGRATION_10_11_SQL.length);
        assertEquals("ALTER TABLE transactions ADD COLUMN refundedAmount "
                + "INTEGER NOT NULL DEFAULT 0",
            AppDatabase.MIGRATION_10_11_SQL[0]);
    }

    @Test
    public void migration9To10TargetsV2SchemaVersion() {
        assertNotNull(AppDatabase.MIGRATION_9_10);
        assertEquals(9, AppDatabase.MIGRATION_9_10.startVersion);
        assertEquals(10, AppDatabase.MIGRATION_9_10.endVersion);
    }

    @Test
    public void migration9To10CreatesEveryV2TableAndUniqueIndex() {
        assertEquals(13, AppDatabase.MIGRATION_9_10_SQL.length);
        String sql = String.join("\n", AppDatabase.MIGRATION_9_10_SQL);
        String[] tables = {
            "accounts", "people", "transaction_splits", "bills", "debts", "debt_payments"
        };
        for (String table : tables) {
            assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS `" + table + "`"));
        }
        String[] indexes = {
            "index_accounts_syncId", "index_people_syncId", "index_people_normalizedKey",
            "index_transaction_splits_syncId", "index_bills_syncId", "index_debts_syncId",
            "index_debt_payments_syncId"
        };
        for (String index : indexes) {
            assertTrue(sql.contains("CREATE UNIQUE INDEX IF NOT EXISTS `" + index + "`"));
        }
    }
}
