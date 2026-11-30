package com.finmana.app.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CategoryTest {
    @Test
    public void convenienceConstructorCreatesUniversalCategoryWithAutomaticVisuals() {
        Category category = new Category("Ăn uống");
        assertEquals(Category.TYPE_ALL, category.typeStr);
        assertEquals("", category.emoji);
        assertEquals("", category.color);
        assertNull(category.getType());
        assertTrue(category.appliesTo(TransactionType.INCOME));
        assertTrue(category.appliesTo(TransactionType.EXPENSE));
    }

    @Test
    public void typedCategoryOnlyAppliesToItsType() {
        Category category = new Category("Lương", TransactionType.INCOME);
        assertEquals(TransactionType.INCOME, category.getType());
        assertTrue(category.appliesTo(TransactionType.INCOME));
        assertFalse(category.appliesTo(TransactionType.EXPENSE));
    }
}
