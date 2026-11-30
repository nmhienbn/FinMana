package com.finmana.app.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(
    entities = {MoneyTransaction.class, ParsePattern.class, Category.class, ExcludedApp.class, Budget.class},
    version = 9,
    exportSchema = false
)
@TypeConverters(Converters.class)
public abstract class AppDatabase extends RoomDatabase {
    public abstract TransactionDao transactionDao();
    public abstract PatternDao patternDao();
    public abstract CategoryDao categoryDao();
    public abstract ExcludedAppDao excludedAppDao();
    public abstract BudgetDao budgetDao();

    private static volatile AppDatabase INSTANCE;

    static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE transactions ADD COLUMN advancedAmount INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE transactions ADD COLUMN debtParty TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE transactions ADD COLUMN reimbursementForSyncId TEXT NOT NULL DEFAULT ''");
        }
    };

    static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE transactions ADD COLUMN internalTransfer INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE transactions ADD COLUMN accountFrom TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE transactions ADD COLUMN accountTo TEXT NOT NULL DEFAULT ''");
        }
    };

    static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS budgets ("
                + "category TEXT NOT NULL PRIMARY KEY, monthlyLimit INTEGER NOT NULL)");
        }
    };

    static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE transactions ADD COLUMN parentSyncId TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE transactions ADD COLUMN splitTotal INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE transactions ADD COLUMN splitPosition INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE transactions ADD COLUMN localRevision INTEGER NOT NULL DEFAULT 0");
            database.execSQL("CREATE INDEX IF NOT EXISTS index_transactions_parentSyncId ON transactions(parentSyncId)");
        }
    };

    static final String MIGRATION_7_8_SQL =
        "ALTER TABLE transactions ADD COLUMN debtKind TEXT NOT NULL DEFAULT ''";

    static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL(MIGRATION_7_8_SQL);
        }
    };

    static final String[] MIGRATION_8_9_SQL = {
        "ALTER TABLE categories ADD COLUMN emoji TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE categories ADD COLUMN color TEXT NOT NULL DEFAULT ''",
        "DELETE FROM categories WHERE id NOT IN (SELECT MIN(id) FROM categories GROUP BY name)",
        "UPDATE categories SET typeStr = 'ALL'"
    };

    static final Migration MIGRATION_8_9 = new Migration(8, 9) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            for (String sql : MIGRATION_8_9_SQL) database.execSQL(sql);
        }
    };

    public static AppDatabase create(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                        context.getApplicationContext(),
                        AppDatabase.class,
                        "finmana.db"
                    ).addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
                        MIGRATION_7_8, MIGRATION_8_9)
                    .allowMainThreadQueries()
                    .build();
                }
            }
        }
        return INSTANCE;
    }
}
