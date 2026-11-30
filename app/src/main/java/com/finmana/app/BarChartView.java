package com.finmana.app;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import com.finmana.app.data.ChartPoint;
import com.google.android.material.color.MaterialColors;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import java.util.ArrayList;
import java.util.List;

public class BarChartView extends View {
    private List<ChartPoint> points = new ArrayList<>();
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int colorIncome;
    private int colorExpense;
    private int colorLabel;
    private int colorGrid;
    private int colorSurface;

    public BarChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        updateThemeColors();
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        textPaint.setTextSize(11f * scaledDensity);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(10f * scaledDensity);
        gridPaint.setStrokeWidth(1f);
        gridPaint.setStyle(Paint.Style.STROKE);
        legendPaint.setTextSize(11f * scaledDensity);
    }

    private void updateThemeColors() {
        colorIncome = ContextCompat.getColor(getContext(), R.color.income);
        colorExpense = ContextCompat.getColor(getContext(), R.color.expense);
        colorLabel = MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorOnSurfaceVariant);
        colorSurface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface);
        colorGrid = ColorUtils.setAlphaComponent(MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorOutline), 45);
        labelPaint.setColor(colorLabel);
        gridPaint.setColor(colorGrid);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateThemeColors();
    }

    public void setPoints(List<ChartPoint> points) {
        this.points = points != null ? points : new ArrayList<>();
        long income = 0, expense = 0;
        for (ChartPoint point : this.points) {
            income += point.income;
            expense += point.expense;
        }
        setContentDescription(getContext().getString(R.string.chart_accessibility_summary,
            MoneyFormat.format(income), MoneyFormat.format(expense)));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (points.isEmpty()) {
            labelPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(getContext().getString(R.string.chart_no_period_data), getWidth() / 2f,
                getHeight() / 2f, labelPaint);
            return;
        }

        updateThemeColors();

        float density = getResources().getDisplayMetrics().density;
        float left = 54f * density;
        float right = getWidth() - 8f * density;
        float top = 12f * density;
        float bottom = getHeight() - 44f * density;
        float legendY = getHeight() - 6f * density;
        long max = 1;
        for (ChartPoint p : points) {
            max = Math.max(max, Math.max(p.income, p.expense));
        }

        float groupWidth = (right - left) / points.size();
        float barWidth = groupWidth * 0.26f;
        float barGap = groupWidth * 0.04f;

        gridPaint.setColor(colorGrid);
        textPaint.setTextAlign(Paint.Align.RIGHT);
        textPaint.setColor(colorLabel);
        for (int i = 0; i <= 4; i++) {
            float y = bottom - ((bottom - top) * i / 4f);
            canvas.drawLine(left, y, right, y, gridPaint);
            canvas.drawText(MoneyFormat.compact(max * i / 4), left - 7f * density,
                y + 4f * density, textPaint);
        }

        for (int i = 0; i < points.size(); i++) {
            ChartPoint p = points.get(i);
            float x = left + i * groupWidth + groupWidth * 0.22f;

            float incomeHeight = (bottom - top) * p.income / max;
            float expenseHeight = (bottom - top) * p.expense / max;

            barPaint.setColor(colorIncome);
            barPaint.setAlpha(255);
            float ir = barWidth * 0.3f;
            barPaint.setShader(new LinearGradient(0, bottom - incomeHeight, 0, bottom,
                lighten(colorIncome), colorIncome, Shader.TileMode.CLAMP));
            drawRoundedBar(canvas, x, bottom - incomeHeight, x + barWidth, bottom, ir);

            barPaint.setColor(colorExpense);
            float ex = x + barWidth + barGap;
            barPaint.setShader(new LinearGradient(0, bottom - expenseHeight, 0, bottom,
                lighten(colorExpense), colorExpense, Shader.TileMode.CLAMP));
            drawRoundedBar(canvas, ex, bottom - expenseHeight, ex + barWidth, bottom, ir);
            barPaint.setShader(null);

            labelPaint.setColor(colorLabel);
            float labelX = x + barWidth + barGap / 2f;
            canvas.drawText(p.label, labelX, bottom + 18f * density, labelPaint);
        }

        legendPaint.setColor(colorIncome);
        canvas.drawCircle(left, legendY - 4f * density, 4f * density, legendPaint);
        canvas.drawText(getContext().getString(R.string.transaction_income),
            left + 10f * density, legendY, legendPaint);
        legendPaint.setColor(colorExpense);
        float secondX = left + 82f * density;
        canvas.drawCircle(secondX, legendY - 4f * density, 4f * density, legendPaint);
        canvas.drawText(getContext().getString(R.string.chart_actual_expense),
            secondX + 10f * density, legendY, legendPaint);
    }

    private int lighten(int color) {
        int translucentColor = ColorUtils.setAlphaComponent(color, 96);
        return ColorUtils.compositeColors(translucentColor, colorSurface);
    }

    private void drawRoundedBar(Canvas canvas, float left, float top, float right, float bottom, float radius) {
        if (top >= bottom) return;
        float r = Math.min(radius, (bottom - top) / 2f);
        r = Math.min(r, (right - left) / 2f);
        if (r <= 0) {
            canvas.drawRect(left, top, right, bottom, barPaint);
            return;
        }
        barPaint.setStyle(Paint.Style.FILL);
        android.graphics.Path path = new android.graphics.Path();
        path.moveTo(left, bottom);
        path.lineTo(left, top + r);
        path.quadTo(left, top, left + r, top);
        path.lineTo(right - r, top);
        path.quadTo(right, top, right, top + r);
        path.lineTo(right, bottom);
        path.close();
        canvas.drawPath(path, barPaint);
    }
}
