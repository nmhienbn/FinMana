package com.finmana.app.data;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;

public class TransactionListFilterTest {
    @Test
    public void categoryTotalsCountOnlyTheMatchingSplitPart() {
        MoneyTransaction parent = transaction("parent", 100_000);
        parent.category = MoneyTransaction.SPLIT_CATEGORY;
        parent.splitTotal = 100_000;
        MoneyTransaction food = part("food", parent, 40_000);
        food.category = "Ăn uống";
        MoneyTransaction transport = part("transport", parent, 60_000);
        transport.category = "Đi lại";
        TransactionFilter.Criteria criteria = new TransactionFilter.Builder()
            .withType(TransactionType.EXPENSE)
            .withCategories(Collections.singletonList("Ăn uống"))
            .build();

        TransactionListFilter.Result result = TransactionListFilter.apply(
            Arrays.asList(parent, food, transport), Long.MIN_VALUE, Long.MAX_VALUE, criteria,
            TransactionListFilter.QuickFilter.ALL, null, null);

        assertEquals(1, result.items.size());
        assertEquals("parent", result.items.get(0).syncId);
        assertEquals(0, result.income);
        assertEquals(40_000, result.expense);
        // Day headers sum this per-row amount, so they also show only the matching part.
        assertEquals(Long.valueOf(-40_000), result.countedNet.get("parent"));
    }

    private static MoneyTransaction part(String id, MoneyTransaction parent, long amount) {
        MoneyTransaction part = transaction(id, amount);
        part.parentSyncId = parent.syncId;
        return part;
    }

    private static MoneyTransaction transaction(String id, long amount) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.syncId = id;
        transaction.type = TransactionType.EXPENSE;
        transaction.amount = amount;
        return transaction;
    }
}
