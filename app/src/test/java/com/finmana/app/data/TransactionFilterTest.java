package com.finmana.app.data;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TransactionFilterTest {
    @Test
    public void filtersByTypeAndCombinesPredicates() {
        MoneyTransaction expense = transaction("expense", TransactionType.EXPENSE, 100_000, 300);
        expense.category = "Ăn uống";
        expense.sourceName = "Ngân hàng Á Châu";
        MoneyTransaction income = transaction("income", TransactionType.INCOME, 100_000, 200);
        income.category = "Lương";
        income.sourceName = "Thủ công";

        TransactionFilter.Criteria criteria = new TransactionFilter.Builder()
            .withType(TransactionType.EXPENSE)
            .withCategories(Collections.singletonList("Ăn uống"))
            .withSources(Collections.singletonList("Ngân hàng Á Châu"))
            .withAmountRange(100_000L, 100_000L)
            .build();

        assertIds(criteria.apply(Arrays.asList(expense, income)), "expense");
        assertTrue(criteria.matches(expense, null));
        assertFalse(criteria.matches(income, null));
    }

    @Test
    public void categoriesMatchSplitPartsWithoutReturningPartsAsRows() {
        MoneyTransaction parent = transaction("parent", TransactionType.EXPENSE, 100_000, 100);
        parent.category = MoneyTransaction.SPLIT_CATEGORY;
        parent.splitTotal = 100_000;
        MoneyTransaction food = part("food", parent, 40_000);
        food.category = "Ăn uống";
        MoneyTransaction transport = part("transport", parent, 60_000);
        transport.category = "Đi lại";
        MoneyTransaction other = transaction("other", TransactionType.EXPENSE, 50_000, 200);
        other.category = "Giải trí";

        TransactionFilter.Criteria criteria = new TransactionFilter.Builder()
            .withCategories(Collections.singletonList("Ăn uống")).build();
        assertIds(criteria.apply(Arrays.asList(parent, food, transport, other)), "parent");

        criteria = criteria.toBuilder()
            .withCategories(Arrays.asList("Đi lại", "Giải trí")).build();
        assertIds(criteria.apply(Arrays.asList(parent, food, transport, other)), "other", "parent");
    }

    @Test
    public void sourcesAreDistinctDimensionsAndIgnoreCase() {
        MoneyTransaction bank = transaction("bank", TransactionType.EXPENSE, 100, 100);
        bank.sourceName = "Ngân hàng Á Châu";
        MoneyTransaction manual = transaction("manual", TransactionType.EXPENSE, 200, 200);
        manual.sourceName = "Thủ công";
        TransactionFilter.Criteria criteria = new TransactionFilter.Builder()
            .withSources(Collections.singletonList("ngân hàng á châu")).build();

        assertIds(criteria.apply(Arrays.asList(bank, manual)), "bank");
    }

    @Test
    public void amountBoundsAreInclusiveAndOptional() {
        MoneyTransaction low = transaction("low", TransactionType.EXPENSE, 99, 100);
        MoneyTransaction minimum = transaction("minimum", TransactionType.EXPENSE, 100, 200);
        MoneyTransaction maximum = transaction("maximum", TransactionType.EXPENSE, 200, 300);
        MoneyTransaction high = transaction("high", TransactionType.EXPENSE, 201, 400);
        List<MoneyTransaction> values = Arrays.asList(low, minimum, maximum, high);

        assertIds(new TransactionFilter.Builder().withAmountRange(100L, 200L).build().apply(values),
            "maximum", "minimum");
        assertIds(new TransactionFilter.Builder().withAmountRange(200L, null).build().apply(values),
            "high", "maximum");
        assertIds(new TransactionFilter.Builder().withAmountRange(null, 100L).build().apply(values),
            "minimum", "low");
    }

    @Test
    public void eachKindUsesMapperPrecedenceAndRepaymentDirection() {
        MoneyTransaction expense = transaction("expense", TransactionType.EXPENSE, 100, 100);
        MoneyTransaction bill = transaction("bill", TransactionType.EXPENSE, 100, 200);
        bill.advancedAmount = 40;
        MoneyTransaction loan = transaction("loan", TransactionType.EXPENSE, 100, 300);
        loan.debtKind = MoneyTransaction.DEBT_KIND_RECEIVABLE_LOAN;
        loan.advancedAmount = 100;
        MoneyTransaction repayment = transaction("repayment", TransactionType.EXPENSE, 100, 400);
        repayment.reimbursementForSyncId = "debt-1";
        MoneyTransaction received = transaction("received", TransactionType.INCOME, 100, 500);
        received.reimbursementForSyncId = "debt-2";
        MoneyTransaction transfer = transaction("transfer", TransactionType.EXPENSE, 100, 600);
        transfer.internalTransfer = true;
        transfer.advancedAmount = 100;
        MoneyTransaction income = transaction("income", TransactionType.INCOME, 100, 700);
        List<MoneyTransaction> values = Arrays.asList(expense, bill, loan, repayment, received,
            transfer, income);

        assertKind(values, TransactionFilter.Kind.EXPENSE, "expense");
        assertKind(values, TransactionFilter.Kind.BILL_OR_ADVANCE, "bill");
        assertKind(values, TransactionFilter.Kind.RECEIVABLE_LOAN, "loan");
        assertKind(values, TransactionFilter.Kind.REPAYMENT, "repayment");
        assertKind(values, TransactionFilter.Kind.REPAYMENT_RECEIVED, "received");
        assertKind(values, TransactionFilter.Kind.INTERNAL_TRANSFER, "transfer");
        assertKind(values, TransactionFilter.Kind.INCOME, "income");
    }

    @Test
    public void debtPersonMatchesNormalizedNamesAndSplitParts() {
        MoneyTransaction direct = transaction("direct", TransactionType.EXPENSE, 100, 100);
        direct.debtParty = "NGUYEN VAN A";
        MoneyTransaction parent = transaction("parent", TransactionType.EXPENSE, 100, 200);
        parent.splitTotal = 100;
        MoneyTransaction part = part("part", parent, 100);
        part.debtParty = "Bảo Ngọc";
        MoneyTransaction other = transaction("other", TransactionType.EXPENSE, 100, 300);
        other.debtParty = "Minh Anh";

        TransactionFilter.Criteria criteria = new TransactionFilter.Builder()
            .withDebtPerson("bao ngoc").build();
        assertIds(criteria.apply(Arrays.asList(direct, parent, part, other)), "parent");
        criteria = criteria.toBuilder().withDebtPerson("nguyen van a").build();
        assertIds(criteria.apply(Arrays.asList(direct, parent, part, other)), "direct");
    }

    @Test
    public void debtPersonIncludesRepaymentsOfThatPersonsRows() {
        MoneyTransaction parent = transaction("parent", TransactionType.EXPENSE, 100, 200);
        parent.splitTotal = 100;
        MoneyTransaction part = part("part", parent, 100);
        part.debtParty = "Bảo Ngọc";
        MoneyTransaction repaid = transaction("repaid", TransactionType.INCOME, 40, 400);
        repaid.reimbursementForSyncId = "part";
        MoneyTransaction unrelated = transaction("unrelated", TransactionType.INCOME, 40, 300);
        unrelated.reimbursementForSyncId = "missing";

        TransactionFilter.Criteria criteria = new TransactionFilter.Builder()
            .withDebtPerson("Bảo Ngọc").build();
        assertIds(criteria.apply(Arrays.asList(parent, part, repaid, unrelated)),
            "repaid", "parent");
    }

    @Test
    public void countsOnlyPartsSelectedByCategoryOrPerson() {
        MoneyTransaction parent = transaction("parent", TransactionType.EXPENSE, 180, 200);
        MoneyTransaction shopping = part("shopping", parent, 100);
        shopping.category = "Mua sắm";
        MoneyTransaction travel = part("travel", parent, 80);
        travel.category = "Đi lại";

        TransactionFilter.Criteria criteria = new TransactionFilter.Builder()
            .withCategories(Arrays.asList("Mua sắm")).build();
        assertTrue(criteria.countsPart(shopping));
        assertFalse(criteria.countsPart(travel));
        assertTrue(TransactionFilter.Criteria.DEFAULT.countsPart(travel));
    }

    @Test
    public void supportsEverySortOrderAndNewestTieBreakForAmounts() {
        MoneyTransaction oldSmall = transaction("old-small", TransactionType.EXPENSE, 100, 100);
        MoneyTransaction newestMiddle = transaction("newest-middle", TransactionType.EXPENSE, 200, 400);
        MoneyTransaction newestLarge = transaction("newest-large", TransactionType.EXPENSE, 300, 300);
        MoneyTransaction olderMiddle = transaction("older-middle", TransactionType.EXPENSE, 200, 200);
        List<MoneyTransaction> values = Arrays.asList(oldSmall, newestMiddle, newestLarge, olderMiddle);

        assertIds(criteria(TransactionFilter.SortOrder.NEWEST).apply(values),
            "newest-middle", "newest-large", "older-middle", "old-small");
        assertIds(criteria(TransactionFilter.SortOrder.OLDEST).apply(values),
            "old-small", "older-middle", "newest-large", "newest-middle");
        assertIds(criteria(TransactionFilter.SortOrder.AMOUNT_DESC).apply(values),
            "newest-large", "newest-middle", "older-middle", "old-small");
        assertIds(criteria(TransactionFilter.SortOrder.AMOUNT_ASC).apply(values),
            "old-small", "newest-middle", "older-middle", "newest-large");
    }

    @Test
    public void clearFiltersRetainsSortAndDefaultHasNoActivePredicates() {
        TransactionFilter.Criteria filtered = new TransactionFilter.Builder()
            .withType(TransactionType.INCOME)
            .withCategories(Collections.singletonList("Lương"))
            .withSortOrder(TransactionFilter.SortOrder.OLDEST)
            .withDebtPerson("Minh Anh").build();
        TransactionFilter.Criteria cleared = filtered.clearFilters();

        assertFalse(TransactionFilter.Criteria.DEFAULT.hasActiveFilters());
        assertTrue(filtered.hasActiveFilters());
        assertFalse(cleared.hasActiveFilters());
        assertEquals(TransactionFilter.SortOrder.OLDEST, cleared.sortOrder);
    }

    private static TransactionFilter.Criteria criteria(TransactionFilter.SortOrder order) {
        return new TransactionFilter.Builder().withSortOrder(order).build();
    }

    private static void assertKind(List<MoneyTransaction> values, TransactionFilter.Kind kind,
                                   String expectedId) {
        TransactionFilter.Criteria criteria = new TransactionFilter.Builder()
            .withKinds(Collections.singletonList(kind)).build();
        assertIds(criteria.apply(values), expectedId);
    }

    private static void assertIds(List<MoneyTransaction> values, String... expectedIds) {
        assertEquals(expectedIds.length, values.size());
        for (int i = 0; i < expectedIds.length; i++) {
            assertEquals(expectedIds[i], values.get(i).syncId);
        }
    }

    private static MoneyTransaction part(String id, MoneyTransaction parent, long amount) {
        MoneyTransaction part = transaction(id, parent.type, amount, parent.occurredAt);
        part.parentSyncId = parent.syncId;
        return part;
    }

    private static MoneyTransaction transaction(String id, TransactionType type, long amount,
                                                long occurredAt) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.syncId = id;
        transaction.type = type;
        transaction.amount = amount;
        transaction.occurredAt = occurredAt;
        return transaction;
    }
}
