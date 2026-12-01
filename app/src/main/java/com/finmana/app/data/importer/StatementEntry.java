package com.finmana.app.data.importer;

import com.finmana.app.data.TransactionType;

/** A transaction parsed from a statement row. */
public class StatementEntry {
    public long occurredAt;
    public TransactionType type;
    public long amount;
    public String description = "";
    public String counterparty = "";
    public String counterpartyBank = "";
    public String reference = "";
}
