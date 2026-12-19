package com.keluarga.timertv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.Locale;

/**
 * Braun-style 7-day minimal thin-bar chart with dynamic daily quota amber hairline.
 */
public final class WeeklyChartView extends View {
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint quotaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint quotaLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();

    private String[] dayLabels = {"Kam", "Jum", "Sab", "Min", "Sen", "Sel", "Rab"};
    private int[] minutes = {0, 0, 0, 0, 0, 0, 0};
    private int quotaMinutes = 480;

    public WeeklyChartView(Context ctx) {
        super(ctx);
        TimerPalette.initFonts(ctx);

        linePaint.setColor(TimerPalette.LINE);
        linePaint.setStrokeWidth(Math.max(1f, TimerPalette.dp(ctx, 0.75f)));

        quotaPaint.setColor(TimerPalette.AMBER);
        quotaPaint.setAlpha(150);
        quotaPaint.setStrokeWidth(Math.max(1f, TimerPalette.dp(ctx, 0.75f)));

        float textPx = TimerPalette.dp(ctx, 10f);
        valPaint.setTextSize(textPx);
        valPaint.setTextAlign(Paint.Align.CENTER);
        valPaint.setTypeface(TimerPalette.mono(ctx));

        dayPaint.setTextSize(textPx);
        dayPaint.setTextAlign(Paint.Align.CENTER);
        dayPaint.setTypeface(TimerPalette.sans(ctx));

        quotaLabelPaint.setTextSize(textPx);
        quotaLabelPaint.setTextAlign(Paint.Align.LEFT);
        quotaLabelPaint.setColor(TimerPalette.AMBER);
        quotaLabelPaint.setTypeface(TimerPalette.mono(ctx));
    }

    public void setData(String[] labels, int[] dailyMinutes, int quotaMin) {
        if (labels != null && labels.length == 7) {
            this.dayLabels = labels;
        }
        if (dailyMinutes != null && dailyMinutes.length == 7) {
            this.minutes = dailyMinutes;
        }
        this.quotaMinutes = Math.max(0, quotaMin);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float d = getResources().getDisplayMetrics().density;
        float topPad = 20f * d;
        float bottomPad = 24f * d;
        float rightLabelArea = quotaMinutes > 0 ? 28f * d : 0f;
        float chartW = Math.max(1f, w - rightLabelArea);
        float baseY = h - bottomPad;
        float maxBarH = Math.max(12f * d, baseY - topPad);

        int maxMin = Math.max(600, quotaMinutes > 0 ? Math.round(quotaMinutes * 1.35f) : 600);
        for (int m : minutes) {
            if (m + 60 > maxMin) maxMin = m + 60;
        }

        // Quota amber hairline behind bars
        if (quotaMinutes > 0) {
            float qY = baseY - (quotaMinutes / (float) maxMin) * maxBarH;
            canvas.drawLine(0f, qY, chartW - 6f * d, qY, quotaPaint);
            String qText = (quotaMinutes / 60) + "j";
            canvas.drawText(qText, chartW, qY + 3.5f * d, quotaLabelPaint);
        }

        // Baseline hairline
        canvas.drawLine(0f, baseY, w, baseY, linePaint);

        float colW = chartW / 7f;
        float barW = Math.min(18f * d, colW * 0.42f);
        float corner = 2.5f * d;

        for (int i = 0; i < 7; i++) {
            float cx = colW * i + colW * 0.5f;
            int min = Math.max(0, minutes[i]);
            float bh = min == 0 ? 2f * d : Math.max(4f * d, (min / (float) maxMin) * maxBarH);
            float top = baseY - bh;
            boolean today = (i == 6);
            boolean over = (quotaMinutes > 0 && min > quotaMinutes);

            if (over) {
                barPaint.setColor(TimerPalette.ALERT);
            } else if (today) {
                barPaint.setColor(TimerPalette.INK);
            } else {
                barPaint.setColor(TimerPalette.BAR_MUTED);
            }

            barRect.set(cx - barW * 0.5f, top, cx + barW * 0.5f, baseY);
            canvas.drawRoundRect(barRect, corner, corner, barPaint);

            // Value label above bar
            float hours = min / 60f;
            String valStr = String.format(Locale.US, "%.1f", hours).replace('.', ',');
            valPaint.setColor(today ? TimerPalette.INK : TimerPalette.INK_MUTED);
            valPaint.setTypeface(today ? TimerPalette.monoSemi(getContext()) : TimerPalette.mono(getContext()));
            canvas.drawText(valStr, cx, top - 6f * d, valPaint);

            // Day label below baseline
            dayPaint.setColor(today ? TimerPalette.INK : TimerPalette.INK_MUTED);
            dayPaint.setTypeface(today ? TimerPalette.sansSemi(getContext()) : TimerPalette.sans(getContext()));
            canvas.drawText(dayLabels[i], cx, baseY + 16f * d, dayPaint);
        }
    }
}
