package com.keluarga.geminitv.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

/**
 * Authentic 4-pointed Google Gemini Sparkle with Blue -> Violet -> Rose gradient
 * and optional smooth pulse animation while Gemini is listening or thinking.
 */
public final class GeminiSparkleView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private ValueAnimator pulseAnimator;
    private float pulseScale = 1.0f;

    public GeminiSparkleView(Context context) {
        super(context);
        paint.setStyle(Paint.Style.FILL);
    }

    public void setAnimating(boolean animating) {
        if (animating) {
            if (pulseAnimator != null && pulseAnimator.isRunning()) {
                return;
            }
            pulseAnimator = ValueAnimator.ofFloat(0.88f, 1.08f);
            pulseAnimator.setDuration(850L);
            pulseAnimator.setRepeatMode(ValueAnimator.REVERSE);
            pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
            pulseAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
            pulseAnimator.addUpdateListener(anim -> {
                pulseScale = (Float) anim.getAnimatedValue();
                invalidate();
            });
            pulseAnimator.start();
        } else {
            if (pulseAnimator != null) {
                pulseAnimator.cancel();
                pulseAnimator = null;
            }
            pulseScale = 1.0f;
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildPath(w, h);
    }

    private void rebuildPath(int w, int h) {
        path.reset();
        float size = Math.min(w, h);
        if (size <= 0f) {
            return;
        }
        float ox = (w - size) * 0.5f;
        float oy = (h - size) * 0.5f;
        float half = size * 0.5f;
        float c = size * 0.28125f; // matches 13.5 / 48 Bezier curvature from FigCraft

        path.moveTo(ox + half, oy);
        path.cubicTo(ox + half, oy + c, ox + size - c, oy + half, ox + size, oy + half);
        path.cubicTo(ox + size - c, oy + half, ox + half, oy + size - c, ox + half, oy + size);
        path.cubicTo(ox + half, oy + size - c, ox + c, oy + half, ox, oy + half);
        path.cubicTo(ox + c, oy + half, ox + half, oy + c, ox + half, oy);
        path.close();

        paint.setShader(new LinearGradient(
                ox, oy, ox + size, oy + size,
                new int[] { GeminiTheme.BRAND_BLUE, GeminiTheme.BRAND_VIOLET, GeminiTheme.BRAND_ROSE },
                new float[] { 0f, 0.52f, 1f },
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (pulseScale != 1.0f) {
            canvas.save();
            canvas.scale(pulseScale, pulseScale, getWidth() * 0.5f, getHeight() * 0.5f);
            canvas.drawPath(path, paint);
            canvas.restore();
        } else {
            canvas.drawPath(path, paint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        setAnimating(false);
        super.onDetachedFromWindow();
    }
}
