package com.finmana.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.finmana.app.data.CalendarGrid;
import com.google.android.material.color.MaterialColors;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;

/** Fixed 6x7, Monday-first month grid with range bands and non-scrolling paging. */
public final class PeriodMonthGridView extends View {
    private static final int CELL_DP = 44;

    private final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint todayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float density = getResources().getDisplayMetrics().density;
    private final float cellSize = CELL_DP * density;

    private YearMonth displayedMonth = YearMonth.now();
    private List<LocalDate> dates = CalendarGrid.monthDays(displayedMonth);
    private LocalDate selectionStart;
    private LocalDate selectionEnd;
    private boolean showRangeBands;
    private int downIndex = -1;
    private OnDateClickListener listener;

    public interface OnDateClickListener {
        void onDateClick(@NonNull LocalDate date);
    }

    public PeriodMonthGridView(Context context) {
        this(context, null);
    }

    public PeriodMonthGridView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        int primary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary);
        int band = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimaryContainer);
        bandPaint.setColor(ColorUtils.setAlphaComponent(band, 102));
        selectedPaint.setColor(primary);
        selectedPaint.setStyle(Paint.Style.FILL);
        todayPaint.setColor(primary);
        todayPaint.setStyle(Paint.Style.STROKE);
        todayPaint.setStrokeWidth(density);
        textPaint.setColor(MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorOnSurface));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16,
            getResources().getDisplayMetrics()));
        setClickable(true);
        setFocusable(true);
        setContentDescription(context.getString(R.string.period_picker_day_grid_description));
    }

    public void setOnDateClickListener(@Nullable OnDateClickListener listener) {
        this.listener = listener;
    }

    public void setSelection(@NonNull YearMonth month, @Nullable LocalDate start,
                             @Nullable LocalDate end, boolean rangeBands) {
        displayedMonth = month;
        dates = CalendarGrid.monthDays(month);
        selectionStart = start;
        selectionEnd = end;
        showRangeBands = rangeBands;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredWidth = Math.round(7 * cellSize) + getPaddingLeft() + getPaddingRight();
        int desiredHeight = Math.round(6 * cellSize) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        float height = getHeight() - getPaddingTop() - getPaddingBottom();
        float cellWidth = width / CalendarGrid.DAYS_PER_WEEK;
        float rowHeight = height / CalendarGrid.WEEKS_PER_MONTH;

        if (showRangeBands && selectionStart != null && selectionEnd != null
                && !selectionStart.equals(selectionEnd)) {
            for (int row = 0; row < CalendarGrid.WEEKS_PER_MONTH; row++) {
                LocalDate first = dates.get(row * CalendarGrid.DAYS_PER_WEEK);
                LocalDate last = dates.get(row * CalendarGrid.DAYS_PER_WEEK + 6);
                if (last.isBefore(selectionStart) || first.isAfter(selectionEnd)) continue;
                float top = getPaddingTop() + row * rowHeight + 2 * density;
                rect.set(getPaddingLeft() + 2 * density, top,
                    getPaddingLeft() + width - 2 * density, top + rowHeight - 4 * density);
                canvas.drawRoundRect(rect, rowHeight / 2f, rowHeight / 2f, bandPaint);
            }
        }

        LocalDate today = LocalDate.now();
        float radius = Math.min(cellWidth, rowHeight) / 2f - 4 * density;
        for (int index = 0; index < dates.size(); index++) {
            LocalDate date = dates.get(index);
            if (!YearMonth.from(date).equals(displayedMonth)) continue;
            int row = index / CalendarGrid.DAYS_PER_WEEK;
            int column = index % CalendarGrid.DAYS_PER_WEEK;
            float centerX = getPaddingLeft() + (column + 0.5f) * cellWidth;
            float centerY = getPaddingTop() + (row + 0.5f) * rowHeight;
            boolean selected = date.equals(selectionStart) || date.equals(selectionEnd);
            if (selected) {
                selectedPaint.setColor(MaterialColors.getColor(this,
                    com.google.android.material.R.attr.colorPrimary));
                canvas.drawCircle(centerX, centerY, radius, selectedPaint);
            } else if (date.equals(today)) {
                canvas.drawCircle(centerX, centerY, radius, todayPaint);
            }
            textPaint.setColor(selected
                ? MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnPrimary)
                : MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface));
            String value = String.format(Locale.getDefault(), "%02d", date.getDayOfMonth());
            float baseline = centerY - (textPaint.ascent() + textPaint.descent()) / 2f;
            canvas.drawText(value, centerX, baseline, textPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downIndex = dateIndexAt(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_CANCEL:
                downIndex = -1;
                return true;
            case MotionEvent.ACTION_UP:
                int upIndex = dateIndexAt(event.getX(), event.getY());
                if (downIndex >= 0 && downIndex == upIndex) {
                    LocalDate date = dates.get(upIndex);
                    if (YearMonth.from(date).equals(displayedMonth) && listener != null) {
                        listener.onDateClick(date);
                    }
                    performClick();
                }
                downIndex = -1;
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private int dateIndexAt(float x, float y) {
        float left = getPaddingLeft();
        float top = getPaddingTop();
        if (x < left || y < top || x >= getWidth() - getPaddingRight()
                || y >= getHeight() - getPaddingBottom()) return -1;
        int column = (int) ((x - left) / ((getWidth() - left - getPaddingRight()) / 7f));
        int row = (int) ((y - top) / ((getHeight() - top - getPaddingBottom()) / 6f));
        if (column < 0 || column > 6 || row < 0 || row > 5) return -1;
        return row * 7 + column;
    }
}
