package com.finmana.app.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class CategoryChangePlannerTest {
    private static final List<String> EXISTING = Arrays.asList("Ăn uống", "Lương", "Chưa phân loại");

    @Test
    public void saveNameIsTrimmedAndCanKeepOriginalCaseInsensitively() {
        assertEquals("Du lịch", CategoryChangePlanner.validateSaveName(
            null, "  Du lịch  ", EXISTING));
        assertEquals("ĂN UỐNG", CategoryChangePlanner.validateSaveName(
            "Ăn uống", "ĂN UỐNG", EXISTING));
    }

    @Test(expected = IllegalArgumentException.class)
    public void emptyNameIsRejected() {
        CategoryChangePlanner.validateSaveName(null, "   ", EXISTING);
    }

    @Test(expected = IllegalArgumentException.class)
    public void splitPlaceholderIsRejected() {
        CategoryChangePlanner.validateSaveName(null, MoneyTransaction.SPLIT_CATEGORY, EXISTING);
    }

    @Test(expected = IllegalArgumentException.class)
    public void anotherCategoryNameIsRejectedCaseInsensitively() {
        CategoryChangePlanner.validateSaveName("Du lịch", "lƯƠng", EXISTING);
    }

    @Test(expected = IllegalArgumentException.class)
    public void uncategorizedCannotBeRenamed() {
        CategoryChangePlanner.validateSaveName("Chưa phân loại", "Khác", EXISTING);
    }

    @Test
    public void uncategorizedVisualChangesCanStillBeSaved() {
        assertEquals("Chưa phân loại", CategoryChangePlanner.validateSaveName(
            "Chưa phân loại", "Chưa phân loại", EXISTING));
    }

    @Test
    public void mergeAndDeletePlansTrimTargetsAndDefaultDeleteReassignment() {
        assertEquals("Ăn uống", CategoryChangePlanner.validateMergeNames("Quà", " Ăn uống "));
        assertEquals("Chưa phân loại", CategoryChangePlanner.reassignmentForDelete("Quà", null));
        assertEquals("Ăn uống", CategoryChangePlanner.reassignmentForDelete("Quà", " Ăn uống "));
    }

    @Test(expected = IllegalArgumentException.class)
    public void mergeCannotDeleteUncategorized() {
        CategoryChangePlanner.validateMergeNames("Chưa phân loại", "Khác");
    }

    @Test(expected = IllegalArgumentException.class)
    public void deleteCannotDeleteUncategorized() {
        CategoryChangePlanner.reassignmentForDelete("Chưa phân loại", null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void deleteCannotReassignToItself() {
        CategoryChangePlanner.reassignmentForDelete("Quà", "quà");
    }

    @Test
    public void mergeBudgetsSumsBothLimitsWithoutLosingAnOnlyBudget() {
        assertEquals(Long.valueOf(150), CategoryChangePlanner.mergedBudgetLimit(100L, 50L));
        assertEquals(Long.valueOf(100), CategoryChangePlanner.mergedBudgetLimit(100L, null));
        assertEquals(Long.valueOf(50), CategoryChangePlanner.mergedBudgetLimit(null, 50L));
        assertNull(CategoryChangePlanner.mergedBudgetLimit(null, null));
    }

    @Test
    public void sheetTypeNormalizationAcceptsKnownTypesAndDefaultsToAll() {
        assertEquals("INCOME", CategoryChangePlanner.normalizeType(" income "));
        assertEquals("EXPENSE", CategoryChangePlanner.normalizeType("expense"));
        assertEquals(Category.TYPE_ALL, CategoryChangePlanner.normalizeType("ALL"));
        assertEquals(Category.TYPE_ALL, CategoryChangePlanner.normalizeType(""));
        assertEquals(Category.TYPE_ALL, CategoryChangePlanner.normalizeType("unknown"));
        assertEquals(Category.TYPE_ALL, CategoryChangePlanner.normalizeType(null));
    }
}
