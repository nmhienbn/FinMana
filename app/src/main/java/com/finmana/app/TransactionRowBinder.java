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
        TextView missingNote = row.findViewById(R.id.textMissingNoteTag);
        TextView purpose = row.findViewById(R.id.textPurpose);
        TextView amount = row.findViewById(R.id.textAmount);
        View sync = row.findViewById(R.id.textSync);
        TextView icon = row.findViewById(R.id.textCategoryIcon);
        MaterialCardView iconContainer = row.findViewById(R.id.iconContainer);

        boolean hasNote = tx.note != null && !tx.note.trim().isEmpty();
        boolean split = tx.isSplitParent();
        int partCount = parts == null ? 0 : parts.size();
        String counterparty = hasNote ? null : CounterpartyExtractor.extract(tx.rawNotification);
        title.setText(hasNote ? tx.note.trim()
            : counterparty != null ? counterparty : tx.sourceName);
        int normalText = MaterialColors.getColor(title, com.google.android.material.R.attr.colorOnSurface);
        int mutedText = MaterialColors.getColor(title, com.google.android.material.R.attr.colorOnSurfaceVariant);
        title.setTextColor(hasNote || counterparty != null || split ? normalText : mutedText);
        title.setTypeface(Typeface.DEFAULT, hasNote || split ? Typeface.BOLD : Typeface.NORMAL);
        missingNote.setVisibility(SplitSupport.needsNote(tx, parts) ? View.VISIBLE : View.GONE);

        String time = new SimpleDateFormat("HH:mm", Locale.getDefault())
            .format(new Date(tx.occurredAt));
        String categories = tx.category;
        if (split && parts != null) {
            java.util.Set<String> names = new java.util.LinkedHashSet<>();
            for (MoneyTransaction part : parts) names.add(part.category);
            if (!names.isEmpty()) categories = android.text.TextUtils.join(" · ", names);
        }
        subtitle.setText(categories + " · " + tx.sourceName + " · " + time);

        String purposeText = split ? (partCount > 0 ? partCount + " phần  ›" : "Tách khoản")
            : tx.internalTransfer ? "Chuyển nội bộ"
            : tx.isReimbursement() ? "Hoàn ứng"
            : tx.isAdvance() ? "Ứng hộ " + MoneyFormat.format(tx.advancedAmount)
                + (tx.debtParty.isEmpty() ? "" : " · " + tx.debtParty) : "";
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
            mismatch.setText(different ? "Lệch " + MoneyFormat.format(Math.abs(tx.amount - tx.splitTotal)) : "");
            mismatch.setVisibility(different ? View.VISIBLE : View.GONE);
        }

        boolean income = tx.type == TransactionType.INCOME;
        String amountText = tx.internalTransfer ? "↔ " + MoneyFormat.format(Math.abs(tx.amount))
            : MoneyFormat.signed(tx.amount, income);
        amount.setText(amountText);
        int incomeColor = ContextCompat.getColor(context, R.color.income);
        amount.setTextColor(income && !tx.internalTransfer ? incomeColor : normalText);

        int iconColor = tx.internalTransfer ? ContextCompat.getColor(context, R.color.transfer)
            : income ? incomeColor : normalText;
        int iconBackground = tx.internalTransfer
            ? ContextCompat.getColor(context, R.color.transferContainer)
            : ContextCompat.getColor(context,
                income ? R.color.incomeContainer : R.color.expenseContainer);
        icon.setText(split ? "" : categorySymbol(tx.category));
        icon.setCompoundDrawablesRelativeWithIntrinsicBounds(
            split ? R.drawable.ic_split : 0, 0, 0, 0);
        icon.setTextColor(iconColor);
        TextViewCompat.setCompoundDrawableTintList(icon, ColorStateList.valueOf(iconColor));
        iconContainer.setCardBackgroundColor(iconBackground);

        if (sync instanceof ImageView) {
            sync.setVisibility(!recycleBin && !tx.synced ? View.VISIBLE : View.GONE);
            sync.setContentDescription("Chờ đồng bộ");
        } else if (sync instanceof TextView) {
            ((TextView) sync).setText(recycleBin ? "Đã xóa" : "");
        }
    }

    private static String categorySymbol(String category) {
        if (category == null || category.trim().isEmpty()) return "?";
        String value = category.trim();
        int firstCodePoint = value.codePointAt(0);
        String symbol = new String(Character.toChars(firstCodePoint));
        return Character.isLetter(firstCodePoint) ? symbol.toUpperCase(Locale.getDefault()) : symbol;
    }
}
