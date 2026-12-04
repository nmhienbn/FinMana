package com.finmana.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

final class GroupedCardDecoration extends RecyclerView.ItemDecoration {
    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;

    GroupedCardDecoration(View anchor) {
        density = anchor.getResources().getDisplayMetrics().density;
        dividerPaint.setColor(MaterialColors.getColor(anchor,
            com.google.android.material.R.attr.colorOutlineVariant));
    }

    @Override
    public void onDrawOver(@NonNull Canvas canvas, @NonNull RecyclerView parent,
                           @NonNull RecyclerView.State state) {
        if (!(parent.getAdapter() instanceof TransactionAdapter)) return;
        TransactionAdapter adapter = (TransactionAdapter) parent.getAdapter();
        float inset = 16 * density;
        float thickness = Math.max(1f, density * 0.5f);
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            int position = parent.getChildAdapterPosition(child);
            if (position == RecyclerView.NO_POSITION || !adapter.hasDivider(position)) continue;
            float bottom = child.getBottom() + child.getTranslationY();
            canvas.drawRect(child.getLeft() + inset, bottom - thickness,
                child.getRight() - inset, bottom, dividerPaint);
        }
    }
}
