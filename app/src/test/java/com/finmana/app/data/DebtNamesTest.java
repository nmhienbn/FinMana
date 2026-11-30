package com.finmana.app.data;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DebtNamesTest {
    @Test
    public void displayAndNormalizeCollapseWhitespaceCaseAndVietnameseAccents() {
        assertEquals("Nguyễn Văn Minh", DebtNames.displayName("  Nguyễn\t Văn\n  Minh  "));
        assertEquals("nguyen van minh", DebtNames.normalize("  NGUYỄN\tVĂN  MINH "));
        assertEquals("dang van hai", DebtNames.normalize("Đặng Văn Hải"));
        assertEquals("", DebtNames.displayName(null));
        assertEquals("", DebtNames.normalize(null));
    }

    @Test
    public void samePersonIsCaseAndAccentInsensitiveButRejectsEmptyNames() {
        assertTrue(DebtNames.samePerson("NGUYEN VAN MINH", " nguyễn   văn minh "));
        assertTrue(DebtNames.samePerson("Đỗ Duy Đạt", "do duy dat"));
        assertFalse(DebtNames.samePerson("An", "Bình"));
        assertFalse(DebtNames.samePerson("", ""));
    }

    @Test
    public void counterpartyMatchingUsesWholeWordSequencesInEitherDirection() {
        assertTrue(DebtNames.matchesCounterparty("NGUYEN VAN MINH", "minh"));
        assertTrue(DebtNames.matchesCounterparty("Minh", "Nguyễn Văn Minh"));
        assertTrue(DebtNames.matchesCounterparty("Nguyễn Văn Minh", "VAN MINH"));
        assertFalse(DebtNames.matchesCounterparty("Nguyễn Văn Minh", "Min"));
        assertFalse(DebtNames.matchesCounterparty("Nguyễn Văn Minh", "Trần Minh"));
        assertFalse(DebtNames.matchesCounterparty("Nguyễn Văn Minh", ""));
    }

    @Test
    public void legacyJoinedPartiesAreSplitTrimmedAndMatchedIndividually() {
        assertEquals(Arrays.asList("Nguyễn Văn Minh", "Trần Bình", "Lan"),
            DebtNames.splitPartyNames(" Nguyễn   Văn Minh, Trần Bình ; ;Lan "));
        assertTrue(DebtNames.matchesCounterparty("An, Nguyễn Văn Minh;Bình", "minh"));
        assertTrue(DebtNames.matchesCounterparty("An; Bình", "binh"));
        assertFalse(DebtNames.matchesCounterparty("An; Bình", "Lan"));
        assertEquals(Collections.emptyList(), DebtNames.splitPartyNames(" , ; "));
    }

    @Test
    public void recentSuggestionsSortByDateDeduplicateAndKeepNewestDisplaySpelling() {
        MoneyTransaction oldMinh = party("nguyen van minh", 10);
        MoneyTransaction binh = party("Trần Bình", 20);
        MoneyTransaction newMinh = party("NGUYỄN   VĂN MINH", 30);
        MoneyTransaction deleted = party("Người đã xóa", 100);
        deleted.deleted = true;

        List<MoneyTransaction> input = Arrays.asList(oldMinh, binh, newMinh, deleted);
        assertEquals(Arrays.asList("NGUYỄN VĂN MINH", "Trần Bình"),
            DebtNames.recentSuggestions(input));
        assertEquals(Collections.singletonList("NGUYỄN VĂN MINH"),
            DebtNames.recentSuggestions(input, 1));
        assertEquals("nguyen van minh", input.get(0).debtParty);
    }

    @Test
    public void suggestionsSplitLegacyNamesAndUseLatestOccurrenceForOrder() {
        MoneyTransaction joined = party("An, Bình", 10);
        MoneyTransaction latest = party("Lan", 20);
        assertEquals(Arrays.asList("Lan", "An", "Bình"),
            DebtNames.recentSuggestions(Arrays.asList(joined, latest)));
        assertEquals(Collections.emptyList(), DebtNames.recentSuggestions(null));
        assertEquals(Collections.emptyList(), DebtNames.recentSuggestions(Arrays.asList(joined), 0));
    }

    private static MoneyTransaction party(String party, long occurredAt) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.debtParty = party;
        transaction.occurredAt = occurredAt;
        return transaction;
    }
}
