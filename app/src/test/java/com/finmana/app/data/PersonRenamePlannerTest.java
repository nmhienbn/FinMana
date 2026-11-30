package com.finmana.app.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class PersonRenamePlannerTest {
    @Test
    public void rewritesWholeLabelCaseInsensitivelyAndNormalizesNewName() {
        assertEquals("Văn Minh", PersonRenamePlanner.rewrittenParty(
            " nguyễn  văn A ", "Nguyễn Văn A", "  Văn   Minh  "));
        assertEquals("NGUYEN VAN MINH", PersonRenamePlanner.rewrittenParty(
            "Nguyen Van Minh", "NGUYEN VAN MINH", "NGUYEN VAN MINH"));
    }

    @Test
    public void preservesAccentsAndDoesNotMatchUnrelatedLabels() {
        assertEquals("Bảo Ngọc", PersonRenamePlanner.rewrittenParty(
            "Bảo Ngọc", "Bao Ngoc", "Minh"));
        assertEquals("An Bảo Ngọc", PersonRenamePlanner.rewrittenParty(
            "An Bảo Ngọc", "Bảo Ngọc", "Minh"));
    }

    @Test
    public void neverRewritesOneNameInsideLegacyMultiNameLabel() {
        String group = "Bảo Ngọc, Văn Minh";
        assertEquals(group, PersonRenamePlanner.rewrittenParty(
            group, "bảo ngọc", "Minh"));
        assertEquals(group, PersonRenamePlanner.rewrittenParty(
            group, "Văn Minh", "Minh"));
        assertEquals("Nhóm bạn", PersonRenamePlanner.rewrittenParty(
            group, "BẢO NGỌC, VĂN MINH", "Nhóm bạn"));
    }

    @Test
    public void nullOrNonMatchingLabelsAreLeftUntouched() {
        assertEquals(null, PersonRenamePlanner.rewrittenParty(null, "Minh", "Nam"));
        assertEquals("", PersonRenamePlanner.rewrittenParty("", "", "Nam"));
        assertFalse(PersonRenamePlanner.sameName("", ""));
        assertTrue(PersonRenamePlanner.sameName("  VĂN   minh ", "văn minh"));
    }

    @Test
    public void aliasesAreParsedCleanedDeduplicatedAndSerialized() {
        List<String> parsed = PersonRenamePlanner.parseAliases(
            " NGUYEN  VAN MINH \n\nnguyen van minh\r\nTECHCOMBANK MINH ");
        assertEquals(Arrays.asList("NGUYEN VAN MINH", "TECHCOMBANK MINH"), parsed);
        parsed.add("Vietcombank Minh");
        assertEquals("NGUYEN VAN MINH\nTECHCOMBANK MINH\nVietcombank Minh",
            PersonRenamePlanner.joinAliases(parsed));
        assertTrue(PersonRenamePlanner.containsName(parsed, " techcombank   minh "));
    }
}
