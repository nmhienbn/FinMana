package com.finmana.app.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.finmana.app.data.v2.AccountEntity;
import com.finmana.app.data.v2.BillEntity;
import com.finmana.app.data.v2.DebtEntity;
import com.finmana.app.data.v2.DebtPaymentEntity;
import com.finmana.app.data.v2.ModelV2Dao;
import com.finmana.app.data.v2.PersonEntity;
import com.finmana.app.data.v2.TransactionSplitEntity;

@Database(
    entities = {MoneyTransaction.class, ParsePattern.class, Category.class, ExcludedApp.class,
        Budget.class, AccountEntity.class, PersonEntity.class, TransactionSplitEntity.class,
        BillEntity.class, DebtEntity.class, DebtPaymentEntity.class},
    version = 11,
    exportSchema = false
)
@TypeConverters(Converters.class)
public abstract class AppDatabase extends RoomDatabase {
    public abstract TransactionDao transactionDao();
    public abstract PatternDao patternDao();
    public abstract CategoryDao categoryDao();
    public abstract ExcludedAppDao excludedAppDao();
    public abstract BudgetDao budgetDao();
    public abstract ModelV2Dao modelV2Dao();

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

    public static final String[] MIGRATION_9_10_SQL = {
        "CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
            + "`syncId` TEXT, `name` TEXT, `bank` TEXT, `maskedNo` TEXT, "
            + "`isOwn` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_accounts_syncId` ON `accounts` (`syncId`)",
        "CREATE TABLE IF NOT EXISTS `people` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
            + "`syncId` TEXT, `displayName` TEXT, `normalizedKey` TEXT, `aliases` TEXT, "
            + "`legacyGroup` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_people_syncId` ON `people` (`syncId`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_people_normalizedKey` "
            + "ON `people` (`normalizedKey`)",
        "CREATE TABLE IF NOT EXISTS `transaction_splits` "
            + "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `syncId` TEXT, "
            + "`transactionSyncId` TEXT, `categoryName` TEXT, `amount` INTEGER NOT NULL, "
            + "`note` TEXT, `position` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_transaction_splits_syncId` "
            + "ON `transaction_splits` (`syncId`)",
        "CREATE TABLE IF NOT EXISTS `bills` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
            + "`syncId` TEXT, `transactionSyncId` TEXT, `title` TEXT, `mode` TEXT, "
            + "`myShare` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_bills_syncId` ON `bills` (`syncId`)",
        "CREATE TABLE IF NOT EXISTS `debts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
            + "`syncId` TEXT, `personSyncId` TEXT, `direction` TEXT, `kind` TEXT, "
            + "`principal` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `billSyncId` TEXT, "
            + "`originTransactionSyncId` TEXT, `splitSyncId` TEXT, `categoryName` TEXT, "
            + "`note` TEXT, `deleted` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_debts_syncId` ON `debts` (`syncId`)",
        "CREATE TABLE IF NOT EXISTS `debt_payments` "
            + "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `syncId` TEXT, "
            + "`debtSyncId` TEXT, `transactionSyncId` TEXT, `amount` INTEGER NOT NULL, "
            + "`paidAt` INTEGER NOT NULL, `note` TEXT)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_debt_payments_syncId` "
            + "ON `debt_payments` (`syncId`)"
    };

    static final Migration MIGRATION_9_10 = new Migration(9, 10) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            for (String sql : MIGRATION_9_10_SQL) database.execSQL(sql);
        }
    };

    public static final String[] MIGRATION_10_11_SQL = {
        "ALTER TABLE transactions ADD COLUMN refundedAmount INTEGER NOT NULL DEFAULT 0"
    };

    static final Migration MIGRATION_10_11 = new Migration(10, 11) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            for (String sql : MIGRATION_10_11_SQL) database.execSQL(sql);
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
                        MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11)
                    .allowMainThreadQueries()
                    .build();
                }
            }
        }
        return INSTANCE;
    }
}
