package com.keluarga.geminitv.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Horizontal Free Tier quota progress bar with Gemini Blue -> Violet -> Rose gradient fill.
 */
public final class QuotaBarView extends View {

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final RectF fillRect = new RectF();
    private float fraction = 0f;

    public QuotaBarView(Context context) {
        super(context);
        trackPaint.setColor(0xFF2B2D2F);
    }

    public void setProgress(int used, int limit) {
        if (limit <= 0) {
            fraction = used > 0 ? 0.15f : 0f;
        } else {
            fraction = Math.max(0f, Math.min(1f, used / (float) limit));
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        trackRect.set(0f, 0f, w, h);
        if (w > 0) {
            fillPaint.setShader(new LinearGradient(
                    0f, 0f, w, 0f,
                    new int[] { GeminiTheme.BRAND_BLUE, GeminiTheme.BRAND_VIOLET, GeminiTheme.BRAND_ROSE },
                    new float[] { 0f, 0.52f, 1f },
                    Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float r = getHeight() * 0.5f;
        canvas.drawRoundRect(trackRect, r, r, trackPaint);
        if (fraction > 0f) {
            float fw = Math.max(getHeight(), getWidth() * fraction);
            fillRect.set(0f, 0f, Math.min(getWidth(), fw), getHeight());
            canvas.drawRoundRect(fillRect, r, r, fillPaint);
        }
    }
}
