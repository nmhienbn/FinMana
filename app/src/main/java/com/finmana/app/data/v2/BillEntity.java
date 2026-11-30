package com.finmana.app.data.v2;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
    tableName = "bills",
    indices = {@Index(value = "syncId", unique = true)}
)
public class BillEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public String syncId;
    public String transactionSyncId;
    public String title;
    public String mode;
    public long myShare;

    public BillEntity() {
    }
}
