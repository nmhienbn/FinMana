package com.finmana.app;

import android.content.Context;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionFilter;

import java.util.ArrayList;
import java.util.List;

/** Maps canonical Vietnamese data values to localized presentation labels. */
public final class DisplayLabels {
    public static final String PURPOSE_REGULAR = "Thu/chi thông thường";
    public static final String PURPOSE_ADVANCE = "Ứng hộ / chia bill";
    public static final String PURPOSE_RECEIVABLE_LOAN = "Cho vay";
    public static final String PURPOSE_REIMBURSEMENT = "Tiền hoàn ứng";
    public static final String PURPOSE_PAYABLE_REPAYMENT = "Trả nợ";
    public static final String PURPOSE_INTERNAL_TRANSFER = "Chuyển khoản nội bộ";
    public static final String PURPOSE_SPLIT = "Tách khoản";

    /** Allows the canonical/display mapping to be verified without Android framework calls. */
    public interface ResourceProvider {
        String get(int stringResourceId);
    }

    public static final class PurposeOption {
        public final String canonicalValue;
        public final String displayLabel;

        private PurposeOption(String canonicalValue, String displayLabel) {
            this.canonicalValue = canonicalValue;
            this.displayLabel = displayLabel;
        }
    }

    private DisplayLabels() {}

    public static String purpose(Context context, String canonicalValue) {
        return purpose(context::getString, canonicalValue);
    }

    static String purpose(ResourceProvider resources, String canonicalValue) {
        int resourceId = purposeResource(canonicalValue);
        return resourceId == 0 ? canonicalValue : resources.get(resourceId);
    }

    public static List<PurposeOption> purposes(Context context) {
        return purposes(context::getString);
    }

    static List<PurposeOption> purposes(ResourceProvider resources) {
        String[] canonicalValues = {
            PURPOSE_REGULAR, PURPOSE_ADVANCE, PURPOSE_RECEIVABLE_LOAN, PURPOSE_REIMBURSEMENT,
            PURPOSE_PAYABLE_REPAYMENT, PURPOSE_INTERNAL_TRANSFER, PURPOSE_SPLIT
        };
        List<PurposeOption> result = new ArrayList<>(canonicalValues.length);
        for (String value : canonicalValues) {
            result.add(new PurposeOption(value, purpose(resources, value)));
        }
        return result;
    }

    private static int purposeResource(String value) {
        if (PURPOSE_REGULAR.equals(value)) return R.string.tx_kind_purpose_regular;
        if (PURPOSE_ADVANCE.equals(value)) return R.string.tx_kind_purpose_advance;
        if (PURPOSE_RECEIVABLE_LOAN.equals(value)) return R.string.tx_kind_purpose_loan;
        if (PURPOSE_REIMBURSEMENT.equals(value)) return R.string.tx_kind_purpose_reimbursement;
        if (PURPOSE_PAYABLE_REPAYMENT.equals(value)) return R.string.tx_kind_purpose_repayment;
        if (PURPOSE_INTERNAL_TRANSFER.equals(value)) return R.string.tx_kind_purpose_internal_transfer;
        if (PURPOSE_SPLIT.equals(value)) return R.string.tx_kind_purpose_split;
        return 0;
    }

    /** Returns unknown and user-created category names unchanged. */
    @Nullable
    public static String category(Context context, @Nullable String canonicalName) {
        return category(context::getString, canonicalName);
    }

    @Nullable
    static String category(ResourceProvider resources, @Nullable String canonicalName) {
        int resourceId = categoryResource(canonicalName);
        return resourceId == 0 ? canonicalName : resources.get(resourceId);
    }

    private static int categoryResource(@Nullable String name) {
        if (name == null) return 0;
        switch (name) {
            case "Lương": return R.string.category_salary;
            case "Thưởng": return R.string.category_bonus;
            case "Đầu tư": return R.string.category_investment;
            case "Bán hàng": return R.string.category_sales;
            case "Thu hộ": return R.string.category_collection_on_behalf;
            case "Khác (thu)": return R.string.category_other_income;
            case "Ăn uống": return R.string.category_food_drink;
            case "Đi lại": return R.string.category_transport;
            case "Mua sắm": return R.string.category_shopping;
            case "Giải trí": return R.string.category_entertainment;
            case "Sức khỏe": return R.string.category_health;
            case "Giáo dục": return R.string.category_education;
            case "Hóa đơn": return R.string.category_bills;
            case "Nhà cửa": return R.string.category_housing;
            case "Chi hộ": return R.string.category_payment_on_behalf;
            case "Chưa phân loại": return R.string.category_uncategorized;
            case "Khác (chi)": return R.string.category_other_expense;
            default:
                return MoneyTransaction.SPLIT_CATEGORY.equals(name)
                    ? R.string.category_multiple : 0;
        }
    }

    public static String sourceName(Context context, @Nullable String sourceName) {
        return "Thủ công".equals(sourceName)
            ? context.getString(R.string.source_manual) : sourceName;
    }

    @StringRes
    public static int filterKind(TransactionFilter.Kind kind) {
        switch (kind) {
            case BILL_OR_ADVANCE: return R.string.tx_kind_bill_title;
            case RECEIVABLE_LOAN: return R.string.tx_kind_loan_title;
            case REPAYMENT: return R.string.tx_kind_repayment_title;
            case REPAYMENT_RECEIVED: return R.string.tx_kind_receive_repayment_title;
            case REFUND: return R.string.tx_kind_refund_title;
            case INTERNAL_TRANSFER: return R.string.tx_kind_purpose_internal_transfer;
            case INCOME: return R.string.tx_kind_income_title;
            case EXPENSE:
            default: return R.string.tx_kind_personal_expense_title;
        }
    }
}
