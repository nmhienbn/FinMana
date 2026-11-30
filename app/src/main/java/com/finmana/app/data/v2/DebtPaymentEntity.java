package com.finmana.app.data.v2;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
    tableName = "debt_payments",
    indices = {@Index(value = "syncId", unique = true)}
)
public class DebtPaymentEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public String syncId;
    public String debtSyncId;
    public String transactionSyncId;
    public long amount;
    public long paidAt;
    public String note;

    public DebtPaymentEntity() {
    }
}
