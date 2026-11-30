package com.finmana.app.data.v2;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
    tableName = "transaction_splits",
    indices = {@Index(value = "syncId", unique = true)}
)
public class TransactionSplitEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public String syncId;
    public String transactionSyncId;
    public String categoryName;
    public long amount;
    public String note;
    public int position;

    public TransactionSplitEntity() {
    }
}
