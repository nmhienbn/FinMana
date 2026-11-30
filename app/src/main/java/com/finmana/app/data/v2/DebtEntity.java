package com.finmana.app.data.v2;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
    tableName = "debts",
    indices = {@Index(value = "syncId", unique = true)}
)
public class DebtEntity {
    public static final String DIRECTION_THEY_OWE = "THEY_OWE";
    public static final String DIRECTION_I_OWE = "I_OWE";
    public static final String KIND_BILL = "BILL";
    public static final String KIND_PAID_FOR_ME = "PAID_FOR_ME";
    public static final String KIND_LOAN = "LOAN";
    public static final String KIND_ADVANCE = "ADVANCE";

    @PrimaryKey(autoGenerate = true)
    public long id;
    public String syncId;
    public String personSyncId;
    public String direction;
    public String kind;
    public long principal;
    public long createdAt;
    public String billSyncId;
    public String originTransactionSyncId;
    public String splitSyncId;
    public String categoryName;
    public String note;
    public boolean deleted;

    public DebtEntity() {
    }
}
