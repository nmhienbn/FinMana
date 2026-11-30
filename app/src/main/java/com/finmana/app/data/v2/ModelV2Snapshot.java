package com.finmana.app.data.v2;

import java.util.ArrayList;
import java.util.List;

/** Complete deterministic projection of the legacy transaction model. */
public final class ModelV2Snapshot {
    public final List<PersonEntity> people = new ArrayList<>();
    public final List<TransactionSplitEntity> splits = new ArrayList<>();
    public final List<BillEntity> bills = new ArrayList<>();
    public final List<DebtEntity> debts = new ArrayList<>();
    public final List<DebtPaymentEntity> payments = new ArrayList<>();

    /** Legacy syncIds for real top-level money movements, excluding generated payable/cash rows. */
    public final List<String> ledgerTransactionSyncIds = new ArrayList<>();
}
