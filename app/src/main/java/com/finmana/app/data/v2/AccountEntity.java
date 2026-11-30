package com.finmana.app.data.v2;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
    tableName = "accounts",
    indices = {@Index(value = "syncId", unique = true)}
)
public class AccountEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public String syncId;
    public String name;
    public String bank;
    public String maskedNo;
    public boolean isOwn;

    public AccountEntity() {
    }
}
