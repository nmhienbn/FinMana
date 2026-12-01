package com.finmana.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DisplayLabelsTest {
    private static DisplayLabels.ResourceProvider englishResources() {
        Map<Integer, String> labels = new HashMap<>();
        labels.put(R.string.tx_kind_purpose_regular, "Regular income/expense");
        labels.put(R.string.tx_kind_purpose_advance, "Share bill / pay for others");
        labels.put(R.string.tx_kind_purpose_loan, "Money lent");
        labels.put(R.string.tx_kind_purpose_reimbursement, "Repayment received");
        labels.put(R.string.tx_kind_purpose_repayment, "Repay debt");
        labels.put(R.string.tx_kind_purpose_internal_transfer, "Internal transfer");
        labels.put(R.string.tx_kind_purpose_split, "Split transaction");
        return resourceId -> labels.containsKey(resourceId)
            ? labels.get(resourceId) : "English label " + resourceId;
    }

    @Test
    public void everyPurposeDisplaySelectionRoundTripsToCanonicalValue() {
        String[] expectedCanonicalValues = {
            "Thu/chi thông thường", "Ứng hộ / chia bill", "Cho vay", "Tiền hoàn ứng", "Trả nợ",
            "Chuyển khoản nội bộ", "Tách khoản"
        };
        List<DisplayLabels.PurposeOption> options = DisplayLabels.purposes(englishResources());
        assertEquals(expectedCanonicalValues.length, options.size());

        for (int i = 0; i < expectedCanonicalValues.length; i++) {
            String displayLabel = options.get(i).displayLabel;
            DisplayLabels.PurposeOption selected = null;
            for (DisplayLabels.PurposeOption option : options) {
                if (option.displayLabel.equals(displayLabel)) selected = option;
            }
            assertEquals(expectedCanonicalValues[i], selected.canonicalValue);
            assertEquals(displayLabel,
                DisplayLabels.purpose(englishResources(), selected.canonicalValue));
        }
    }

    @Test
    public void unknownPurposePassesThroughUnchanged() {
        assertEquals("A custom purpose",
            DisplayLabels.purpose(englishResources(), "A custom purpose"));
    }

    @Test
    public void allBuiltInCategoriesHaveDisplayMappings() {
        String[] canonicalNames = {
            "Lương", "Thưởng", "Đầu tư", "Bán hàng", "Thu hộ", "Khác (thu)",
            "Ăn uống", "Đi lại", "Mua sắm", "Giải trí", "Sức khỏe", "Giáo dục",
            "Hóa đơn", "Nhà cửa", "Chi hộ", "Chưa phân loại", "Khác (chi)",
            "Nhiều danh mục"
        };
        for (String canonicalName : canonicalNames) {
            String displayName = DisplayLabels.category(englishResources(), canonicalName);
            assertNotEquals(canonicalName, displayName);
            assertEquals(displayName, DisplayLabels.category(englishResources(), canonicalName));
        }
    }

    @Test
    public void unknownAndUserCategoriesPassThroughByteForByte() {
        String[] customNames = {
            "Ăn tối với đối tác", "My custom category", "  Thu hộ gia đình  ",
            "food & drink", "Lương "
        };
        for (String customName : customNames) {
            assertEquals(customName, DisplayLabels.category(englishResources(), customName));
        }
        assertNull(DisplayLabels.category(englishResources(), null));
    }
}
