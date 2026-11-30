package com.finmana.app.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import java.util.List;

@Dao
public interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY typeStr, name")
    LiveData<List<Category>> observeAll();

    @Query("SELECT * FROM categories WHERE typeStr = :type OR typeStr = 'ALL' ORDER BY name")
    LiveData<List<Category>> observeByType(String type);

    @Query("SELECT * FROM categories WHERE typeStr = :type OR typeStr = 'ALL' ORDER BY name")
    List<Category> getByType(String type);

    @Query("SELECT * FROM categories ORDER BY name")
    List<Category> getAllList();

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertAll(List<Category> categories);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insert(Category category);

    @Update
    void update(Category category);

    @Query("DELETE FROM categories WHERE id = :id")
    void deleteById(long id);

    @Query("DELETE FROM categories WHERE name = :name AND typeStr = :type")
    void deleteByNameAndType(String name, String type);

    @Query("UPDATE categories SET synced = 1 WHERE name = :name AND typeStr = :type")
    void markSynced(String name, String type);

    @Query("SELECT * FROM budgets WHERE category = :category LIMIT 1")
    Budget getBudget(String category);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertBudget(Budget budget);

    @Query("DELETE FROM budgets WHERE category = :category")
    void deleteBudget(String category);

    @Transaction
    default void saveWithDependencies(Category original, Category updated,
                                      TransactionDao transactionDao) {
        if (original == null) insert(updated);
        else update(updated);
        if (original == null || original.name.equals(updated.name)) return;

        transactionDao.renameCategory(original.name, updated.name);
        Budget budget = getBudget(original.name);
        if (budget != null) {
            deleteBudget(original.name);
            budget.category = updated.name;
            upsertBudget(budget);
        }
    }

    @Transaction
    default void mergeWithDependencies(Category from, Category into,
                                       TransactionDao transactionDao) {
        transactionDao.renameCategory(from.name, into.name);
        Budget source = getBudget(from.name);
        if (source != null) {
            Budget destination = getBudget(into.name);
            Long limit = CategoryChangePlanner.mergedBudgetLimit(source.monthlyLimit,
                destination == null ? null : destination.monthlyLimit);
            deleteBudget(from.name);
            upsertBudget(new Budget(into.name, limit));
        }
        into.synced = false;
        update(into);
        deleteById(from.id);
    }

    @Transaction
    default void deleteWithDependencies(Category category, String reassignTo,
                                        TransactionDao transactionDao) {
        transactionDao.renameCategory(category.name, reassignTo);
        Budget source = getBudget(category.name);
        if (source != null) {
            Budget destination = getBudget(reassignTo);
            Long limit = CategoryChangePlanner.mergedBudgetLimit(source.monthlyLimit,
                destination == null ? null : destination.monthlyLimit);
            deleteBudget(category.name);
            upsertBudget(new Budget(reassignTo, limit));
        }
        deleteById(category.id);
    }
}
