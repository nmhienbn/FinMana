package com.finmana.app.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "budgets")
public class Budget {
    @PrimaryKey
    @NonNull
    public String category;
    public long monthlyLimit;

    public Budget() {
        this.category = "";
        this.monthlyLimit = 0;
    }

    public Budget(@NonNull String category, long monthlyLimit) {
        this.category = category;
        this.monthlyLimit = monthlyLimit;
    }
}
