package com.finmana.app.data.importer;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StatementOwnerExtractorTest {
    @Test
    public void extractsMbSingleCellCustomerName() {
        Set<String> names = StatementOwnerExtractor.extract(Arrays.asList(
            Collections.singletonList("Tên khách hàng/ Customer name: NGUYEN VAN A"),
            Collections.singletonList("Số tài khoản"),
            Collections.singletonList("NGÀY GIAO DỊCH")), 2);

        assertEquals(Collections.singleton("nguyen van a"), names);
    }

    @Test
    public void extractsBidvLabelAndLaterValueCells() {
        Set<String> names = StatementOwnerExtractor.extract(Arrays.asList(
            Arrays.asList("Tên tài khoản /Account Name:", "", "NGUYEN VAN A"),
            Arrays.asList("Khách hàng /Customer:", "NGUYEN VAN A"),
            Collections.singletonList("NGÀY GIAO DỊCH")), 2);

        assertEquals(Collections.singleton("nguyen van a"), names);
    }

    @Test
    public void rejectsNumbersAddressesAndNonNames() {
        Set<String> names = StatementOwnerExtractor.extract(Arrays.asList(
            Collections.singletonList("Customer name: 0000000000"),
            Collections.singletonList("Khách hàng: 123 Nguyen Trai"),
            Collections.singletonList("Account holder: NGUYEN"),
            Collections.singletonList("Tên khách hàng: NGUYEN VAN A, CHI NHANH"),
            Collections.singletonList("NGÀY GIAO DỊCH")), 4);

        assertTrue(names.isEmpty());
    }
}
