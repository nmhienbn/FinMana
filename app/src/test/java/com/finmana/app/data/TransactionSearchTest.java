package com.finmana.app.data;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TransactionSearchTest {
    @Test
    public void searchIgnoresCaseAndVietnameseAccents() {
        MoneyTransaction transaction = transaction(50_000);
        transaction.note = "Cà phê với NGUYEN VAN A";
        transaction.category = "Ăn uống";
        transaction.debtParty = "NGUYEN VAN A";

        assertTrue(TransactionSearch.matches(transaction, null, "CA PHE"));
        assertTrue(TransactionSearch.matches(transaction, null, "an uong"));
        assertTrue(TransactionSearch.matches(transaction, null, "nguyen van a"));
        assertFalse(TransactionSearch.matches(transaction, null, "khong co"));
    }

    @Test
    public void searchChecksSourceDebtAccountsAndRawNotification() {
        MoneyTransaction transaction = transaction(20_000);
        transaction.sourceName = "Ngân hàng Á Châu";
        transaction.debtParty = "NGUYEN VAN A";
        transaction.accountFrom = "Tài khoản chi tiêu";
        transaction.accountTo = "Tài khoản tích lũy";
        transaction.rawNotification = "Biến động số dư";

        assertTrue(TransactionSearch.matches(transaction, null, "ngan hang a chau"));
        assertTrue(TransactionSearch.matches(transaction, null, "nguyen van a"));
        assertTrue(TransactionSearch.matches(transaction, null, "tai khoan chi tieu"));
        assertTrue(TransactionSearch.matches(transaction, null, "tai khoan tich luy"));
        assertTrue(TransactionSearch.matches(transaction, null, "bien dong so du"));
    }

    @Test
    public void splitPartCategoriesNotesAndAmountsMatchParent() {
        MoneyTransaction parent = transaction(100_000);
        parent.splitTotal = 100_000;
        MoneyTransaction first = transaction(40_000);
        first.category = "Ăn uống";
        first.note = "Cà phê";
        MoneyTransaction second = transaction(60_000);
        second.category = "Đi lại";
        second.note = "Xe buýt";

        assertTrue(TransactionSearch.matches(parent, Arrays.asList(first, second), "di lai"));
        assertTrue(TransactionSearch.matches(parent, Arrays.asList(first, second), "ca phe"));
        assertTrue(TransactionSearch.matches(parent, Arrays.asList(first, second), "60k"));
        assertFalse(TransactionSearch.matches(parent,
            Collections.singletonList(first), "xe buyt"));
    }

    @Test
    public void amountQueriesAcceptDigitsGroupingAndThousandsSuffix() {
        MoneyTransaction transaction = transaction(150_000);

        assertTrue(TransactionSearch.matches(transaction, null, "50000"));
        assertTrue(TransactionSearch.matches(transaction, null, "150000"));
        assertTrue(TransactionSearch.matches(transaction, null, "150.000"));
        assertTrue(TransactionSearch.matches(transaction, null, "150k"));
        assertTrue(TransactionSearch.matches(transaction, null, "50"));
        assertFalse(TransactionSearch.matches(transaction, null, "51k"));
    }

    @Test
    public void emptyQueryMatchesAndDeletedSplitPartsAreIgnored() {
        MoneyTransaction parent = transaction(100_000);
        parent.splitTotal = 100_000;
        MoneyTransaction deletedPart = transaction(100_000);
        deletedPart.note = "Cần bỏ qua";
        deletedPart.deleted = true;

        assertTrue(TransactionSearch.matches(parent,
            Collections.singletonList(deletedPart), "  "));
        assertFalse(TransactionSearch.matches(parent,
            Collections.singletonList(deletedPart), "can bo qua"));
    }

    private static MoneyTransaction transaction(long amount) {
        MoneyTransaction transaction = new MoneyTransaction();
        transaction.amount = amount;
        transaction.type = TransactionType.EXPENSE;
        return transaction;
    }
}
