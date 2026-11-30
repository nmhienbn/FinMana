package com.finmana.app.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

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
}
