package com.finmana.app.data.importer;

/** Zero-based row and column positions in a bank statement. */
public class StatementLayout {
    public int headerRow = -1;
    public int dataStartRow = -1;
    public int dateCol = -1;
    public int debitCol = -1;
    public int creditCol = -1;
    public int amountCol = -1;
    public int descriptionCol = -1;
    public int referenceCol = -1;
    public int counterpartyCol = -1;
    public int counterpartyBankCol = -1;
    public String bankKey = "other";
}
