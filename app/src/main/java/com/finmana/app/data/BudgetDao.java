package com.finmana.app.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface BudgetDao {
    @Query("SELECT * FROM budgets ORDER BY category")
    LiveData<List<Budget>> observeAll();

    @Query("SELECT * FROM budgets WHERE category = :category LIMIT 1")
    Budget getByCategory(String category);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(Budget budget);

    @Query("DELETE FROM budgets WHERE category = :category")
    void delete(String category);
}
