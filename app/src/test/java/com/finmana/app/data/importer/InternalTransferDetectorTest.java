package com.finmana.app.data.importer;

import com.finmana.app.data.TransactionType;

import org.junit.Test;

import java.util.Collections;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class InternalTransferDetectorTest {
    private static final Set<String> OWNERS = Collections.singleton("nguyen van a");

    @Test
    public void ownCounterpartyMakesExpenseInternalWithBankLabels() {
        StatementEntry entry = entry(TransactionType.EXPENSE, "NGUYEN VAN A", "BIDV");

        assertTrue(InternalTransferDetector.isInternal(entry, OWNERS));
        assertEquals("MB Bank", InternalTransferDetector.accountFrom(entry, "mb"));
        assertEquals("BIDV", InternalTransferDetector.accountTo(entry, "mb"));
    }

    @Test
    public void ownNameOnlyInDescriptionDoesNotMakeEntryInternal() {
        StatementEntry entry = entry(TransactionType.EXPENSE,
            "CONG TY ABC", "MSCBVNVX");
        entry.description = "NGUYEN VAN A chuyen tien";

        assertFalse(InternalTransferDetector.isInternal(entry, OWNERS));
    }

    @Test
    public void incomeReversesAccountDirectionAndRecognizesSwift() {
        StatementEntry entry = entry(TransactionType.INCOME, "NGUYEN VAN A", "MSCBVNVX");

        assertTrue(InternalTransferDetector.isInternal(entry, OWNERS));
        assertEquals("MB Bank", InternalTransferDetector.accountFrom(entry, "bidv"));
        assertEquals("BIDV", InternalTransferDetector.accountTo(entry, "bidv"));
    }

    @Test
    public void ownerMustBeAWholePhraseAndSameBankCanBeInternal() {
        StatementEntry otherPerson = entry(TransactionType.EXPENSE,
            "XNGUYEN VAN A", "BIDV");
        StatementEntry sameBank = entry(TransactionType.EXPENSE, "NGUYEN VAN A", "MB Bank");

        assertFalse(InternalTransferDetector.isInternal(otherPerson, OWNERS));
        assertTrue(InternalTransferDetector.isInternal(sameBank, OWNERS));
        assertEquals("MB Bank", InternalTransferDetector.accountFrom(sameBank, "mb"));
        assertEquals("MB Bank", InternalTransferDetector.accountTo(sameBank, "mb"));
    }

    private static StatementEntry entry(TransactionType type, String counterparty,
                                        String counterpartyBank) {
        StatementEntry entry = new StatementEntry();
        entry.type = type;
        entry.counterparty = counterparty;
        entry.counterpartyBank = counterpartyBank;
        return entry;
    }
}
