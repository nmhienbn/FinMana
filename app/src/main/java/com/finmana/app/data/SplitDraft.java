package com.finmana.app.data;

/**
 * Mutable editor value for one split part. A null {@link #syncId} denotes a
 * part which has not been persisted yet.
 */
public class SplitDraft implements java.io.Serializable {
    private static final long serialVersionUID = 1L;
    public String syncId;
    public long amount;
    public String category;
    public String note;
    public boolean advance;
    /** Amount carried by this Chi hộ part; zero means the whole part when checked. */
    public long advancedAmount;
    public String debtParty;
    public String reimbursementFor;
    public boolean auto;

    public SplitDraft() {
        syncId = null;
        category = "";
        note = "";
        debtParty = "";
        reimbursementFor = "";
    }

    public SplitDraft(String syncId, long amount, String category, String note,
                      boolean advance, String debtParty, String reimbursementFor,
                      boolean auto) {
        this.syncId = syncId;
        this.amount = amount;
        this.category = category == null ? "" : category;
        this.note = note == null ? "" : note;
        this.advance = advance;
        this.debtParty = debtParty == null ? "" : debtParty;
        this.reimbursementFor = reimbursementFor == null ? "" : reimbursementFor;
        this.auto = auto;
    }
}
