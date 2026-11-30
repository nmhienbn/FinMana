package com.finmana.app.data.v2;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.List;

@Dao
public interface ModelV2Dao {
    @Query("SELECT * FROM people")
    List<PersonEntity> getAllPeople();

    @Query("SELECT * FROM people WHERE syncId = :syncId LIMIT 1")
    PersonEntity getPersonBySyncId(String syncId);

    @Query("DELETE FROM people WHERE syncId = :syncId")
    void deletePersonBySyncId(String syncId);

    /** Includes trashed rows and split parts so a restored legacy row keeps the edited name. */
    @Query("SELECT id FROM transactions WHERE debtParty IS NOT NULL AND debtParty != ''")
    List<Long> getLegacyDebtPartyRowIds();

    @Query("INSERT OR IGNORE INTO people "
        + "(syncId, displayName, normalizedKey, aliases, legacyGroup) "
        + "VALUES (:syncId, :displayName, :normalizedKey, :aliases, :legacyGroup)")
    void insertPersonIgnore(String syncId, String displayName, String normalizedKey,
                            String aliases, boolean legacyGroup);

    @Query("UPDATE people SET displayName = :displayName, normalizedKey = :normalizedKey, "
        + "aliases = :aliases, legacyGroup = :legacyGroup WHERE syncId = :syncId")
    void updatePersonBySyncId(String syncId, String displayName, String normalizedKey,
                              String aliases, boolean legacyGroup);

    default void upsertPeople(List<PersonEntity> people) {
        for (PersonEntity person : people) {
            insertPersonIgnore(person.syncId, person.displayName, person.normalizedKey,
                person.aliases, person.legacyGroup);
            updatePersonBySyncId(person.syncId, person.displayName, person.normalizedKey,
                person.aliases, person.legacyGroup);
        }
    }

    @Query("SELECT * FROM transaction_splits")
    List<TransactionSplitEntity> getAllSplits();

    @Query("SELECT * FROM bills")
    List<BillEntity> getAllBills();

    @Query("SELECT * FROM debts")
    List<DebtEntity> getAllDebts();

    @Query("SELECT * FROM debt_payments")
    List<DebtPaymentEntity> getAllPayments();

    @Query("DELETE FROM transaction_splits")
    void deleteAllSplits();

    @Query("DELETE FROM bills")
    void deleteAllBills();

    @Query("DELETE FROM debts")
    void deleteAllDebts();

    @Query("DELETE FROM debt_payments")
    void deleteAllPayments();

    @Insert
    void insertSplits(List<TransactionSplitEntity> splits);

    @Insert
    void insertBills(List<BillEntity> bills);

    @Insert
    void insertDebts(List<DebtEntity> debts);

    @Insert
    void insertPayments(List<DebtPaymentEntity> payments);

    @Transaction
    default void replaceProjection(ModelV2Snapshot snapshot) {
        deleteAllSplits();
        deleteAllBills();
        deleteAllDebts();
        deleteAllPayments();
        insertSplits(snapshot.splits);
        insertBills(snapshot.bills);
        insertDebts(snapshot.debts);
        insertPayments(snapshot.payments);
        upsertPeople(snapshot.people);
    }

    @Query("SELECT * FROM accounts")
    List<AccountEntity> getAccounts();

    @Insert
    long insertAccount(AccountEntity account);
}
