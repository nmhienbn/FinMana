package com.finmana.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;

import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.SplitSupport;
import com.finmana.app.data.TransactionType;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class TransactionRowBinder {
    private TransactionRowBinder() {}

    static void bind(View row, MoneyTransaction tx, boolean recycleBin) {
        bind(row, tx, recycleBin, null);
    }

    static void bind(View row, MoneyTransaction tx, boolean recycleBin,
                     java.util.List<MoneyTransaction> parts) {
        Context context = row.getContext();
        TextView title = row.findViewById(R.id.textCategory);
        TextView subtitle = row.findViewById(R.id.textNote);
        TextView uncategorizedTag = row.findViewById(R.id.textMissingNoteTag);
        TextView purpose = row.findViewById(R.id.textPurpose);
        TextView amount = row.findViewById(R.id.textAmount);
        View sync = row.findViewById(R.id.textSync);
        ImageView icon = row.findViewById(R.id.textCategoryIcon);
        MaterialCardView iconContainer = row.findViewById(R.id.iconContainer);

        boolean hasNote = tx.note != null && !tx.note.trim().isEmpty();
        boolean split = tx.isSplitParent();
        int partCount = parts == null ? 0 : parts.size();
        String counterparty = hasNote ? null : CounterpartyExtractor.extract(tx.rawNotification);
        String sourceName = DisplayLabels.sourceName(context, tx.sourceName);
        title.setText(hasNote ? tx.note.trim()
            : counterparty != null ? counterparty : sourceName);
        int normalText = MaterialColors.getColor(title, com.google.android.material.R.attr.colorOnSurface);
        int mutedText = MaterialColors.getColor(title, com.google.android.material.R.attr.colorOnSurfaceVariant);
        title.setTextColor(hasNote || counterparty != null || split ? normalText : mutedText);
        title.setTypeface(Typeface.DEFAULT, hasNote || split ? Typeface.BOLD : Typeface.NORMAL);
        uncategorizedTag.setText(R.string.category_uncategorized);
        uncategorizedTag.setVisibility(
            SplitSupport.needsCategory(tx, parts) ? View.VISIBLE : View.GONE);

        String time = new SimpleDateFormat("HH:mm", Locale.getDefault())
            .format(new Date(tx.occurredAt));
        String categories = DisplayLabels.category(context, tx.category);
        if (split && parts != null) {
            java.util.Set<String> names = new java.util.LinkedHashSet<>();
            for (MoneyTransaction part : parts) {
                names.add(DisplayLabels.category(context, part.category));
            }
            if (!names.isEmpty()) categories = android.text.TextUtils.join(" · ", names);
        }
        subtitle.setText(context.getString(R.string.transaction_subtitle, categories, sourceName, time));

        String purposeText;
        if (split) {
            purposeText = partCount > 0 ? context.getResources().getQuantityString(
                R.plurals.split_part_count, partCount, partCount)
                : DisplayLabels.purpose(context, DisplayLabels.PURPOSE_SPLIT);
        } else if (tx.internalTransfer) {
            purposeText = context.getString(R.string.transaction_internal_transfer_short);
        } else if (tx.isRefund()) {
            purposeText = context.getString(R.string.transaction_refund_short);
        } else if (tx.refundedAmount > 0 && tx.refundableAmount() > 0) {
            purposeText = tx.refundedAmount >= tx.refundableAmount()
                ? context.getString(R.string.transaction_refunded_full)
                : context.getString(R.string.transaction_refunded_amount,
                    MoneyFormat.format(tx.refundedAmount));
        } else if (tx.isReimbursement()) {
            purposeText = context.getString(R.string.transaction_reimbursement_short);
        } else if (tx.isAdvance()) {
            String advancedAmount = MoneyFormat.format(tx.advancedAmount);
            purposeText = tx.debtParty.isEmpty()
                ? context.getString(R.string.transaction_advance_amount, advancedAmount)
                : context.getString(R.string.transaction_advance_amount_party,
                    advancedAmount, tx.debtParty);
        } else {
            purposeText = "";
        }
        purpose.setText(purposeText);
        purpose.setVisibility(purposeText.isEmpty() ? View.GONE : View.VISIBLE);
        purpose.setCompoundDrawablesRelativeWithIntrinsicBounds(
            split ? R.drawable.ic_split : 0, 0, 0, 0);
        purpose.setCompoundDrawablePadding(split ? 6 : 0);
        int purposeColor = MaterialColors.getColor(purpose,
            com.google.android.material.R.attr.colorOnPrimaryContainer);
        purpose.setTextColor(purposeColor);
        TextViewCompat.setCompoundDrawableTintList(purpose, ColorStateList.valueOf(purposeColor));
        TextView mismatch = row.findViewById(R.id.textMismatch);
        if (mismatch != null) {
            boolean different = SplitSupport.needsReview(tx, parts);
            mismatch.setText(different ? context.getString(R.string.split_mismatch_amount,
                MoneyFormat.format(Math.abs(tx.amount - tx.splitTotal))) : "");
            mismatch.setVisibility(different ? View.VISIBLE : View.GONE);
        }

        boolean income = tx.type == TransactionType.INCOME;
        String amountText = tx.internalTransfer ? context.getString(R.string.amount_with_sign,
            "↔ ", MoneyFormat.format(Math.abs(tx.amount))) : MoneyFormat.signed(tx.amount, income);
        amount.setText(amountText);
        int incomeColor = ContextCompat.getColor(context, R.color.income);
        int expenseColor = ContextCompat.getColor(context, R.color.expense);
        amount.setTextColor(tx.internalTransfer ? normalText : income ? incomeColor : expenseColor);

        if (!split && !tx.internalTransfer) {
            CategoryIcon.bind(icon, tx.category);
            iconContainer.setCardBackgroundColor(CategoryIcon.containerColor(context, tx.category));
        } else {
            // Internal transfers and split parents keep their semantic icons.
            int iconColor = tx.internalTransfer ? ContextCompat.getColor(context, R.color.transfer)
                : income ? incomeColor : normalText;
            int iconBackground = tx.internalTransfer
                ? ContextCompat.getColor(context, R.color.transferContainer)
                : ContextCompat.getColor(context,
                    income ? R.color.incomeContainer : R.color.expenseContainer);
            icon.setImageResource(split ? R.drawable.ic_split : R.drawable.ic_cat_arrow_left_right);
            icon.setImageTintList(ColorStateList.valueOf(iconColor));
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int padding = Math.round(9 * context.getResources().getDisplayMetrics().density);
            icon.setPadding(padding, padding, padding, padding);
            iconContainer.setCardBackgroundColor(iconBackground);
        }

        if (sync instanceof ImageView) {
            sync.setVisibility(!recycleBin && !tx.synced ? View.VISIBLE : View.GONE);
            sync.setContentDescription(context.getString(R.string.transaction_pending_sync));
        } else if (sync instanceof TextView) {
            ((TextView) sync).setText(recycleBin
                ? context.getString(R.string.transaction_deleted) : "");
        }
    }

}
