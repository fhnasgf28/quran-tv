package com.keluarga.geminitv.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Thin Gemini signature Blue -> Violet -> Rose accent shimmer bar used along capsule/sheet edges.
 */
public final class GeminiShimmerBar extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Matrix matrix = new Matrix();
    private LinearGradient shader;
    private ValueAnimator animator;
    private float phase = 0f;

    public GeminiShimmerBar(Context context) {
        super(context);
    }

    public void setShimmering(boolean active) {
        if (active) {
            if (animator != null && animator.isRunning()) {
                return;
            }
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(1500L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> {
                phase = (Float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        } else {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            phase = 0f;
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rect.set(0f, 0f, w, h);
        if (w > 0) {
            shader = new LinearGradient(
                    0f, 0f, w, 0f,
                    new int[] {
                            GeminiTheme.BRAND_BLUE,
                            GeminiTheme.BRAND_VIOLET,
                            GeminiTheme.BRAND_ROSE,
                            GeminiTheme.BRAND_BLUE
                    },
                    new float[] { 0f, 0.36f, 0.72f, 1f },
                    Shader.TileMode.REPEAT);
            paint.setShader(shader);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (shader == null) {
            return;
        }
        matrix.setTranslate(phase * getWidth(), 0f);
        shader.setLocalMatrix(matrix);
        float r = getHeight() * 0.5f;
        canvas.drawRoundRect(rect, r, r, paint);
    }

    @Override
    protected void onDetachedFromWindow() {
        setShimmering(false);
        super.onDetachedFromWindow();
    }
}
