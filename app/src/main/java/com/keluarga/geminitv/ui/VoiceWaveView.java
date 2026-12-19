package com.keluarga.geminitv.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * 5-bar Gemini gradient audio waveform equalizer that reacts smoothly to live remote mic RMS levels.
 */
public final class VoiceWaveView extends View {

    private static final int[] BAR_COLORS = new int[] {
            0xFF4285F4,
            0xFF6B7CE8,
            0xFF9B72CB,
            0xFFBD6BA0,
            0xFFD96570
    };

    private static final float[] WEIGHTS = new float[] { 0.45f, 0.80f, 1.0f, 0.78f, 0.48f };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float[] currentLevels = new float[] { 0.35f, 0.65f, 0.85f, 0.60f, 0.35f };
    private float targetAmp = 0.35f;
    private float phase = 0f;
    private ValueAnimator animator;

    public VoiceWaveView(Context context) {
        super(context);
    }

    public void setActive(boolean active) {
        if (active) {
            if (animator != null && animator.isRunning()) {
                return;
            }
            animator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
            animator.setDuration(1100L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> {
                phase = (Float) a.getAnimatedValue();
                for (int i = 0; i < currentLevels.length; i++) {
                    float wave = 0.5f + 0.5f * (float) Math.sin(phase + i * 0.9f);
                    float goal = Math.max(0.22f, Math.min(1.0f, (0.28f + targetAmp * 0.72f) * WEIGHTS[i] * (0.65f + 0.35f * wave)));
                    currentLevels[i] += (goal - currentLevels[i]) * 0.32f;
                }
                // Slowly relax RMS target between callbacks
                targetAmp = Math.max(0.25f, targetAmp * 0.94f);
                invalidate();
            });
            animator.start();
        } else {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            targetAmp = 0.25f;
            for (int i = 0; i < currentLevels.length; i++) {
                currentLevels[i] = 0.25f * WEIGHTS[i] + 0.15f;
            }
            invalidate();
        }
    }

    public void updateRmsDb(float rmsdB) {
        // Android SpeechRecognizer typically emits rmsdB in [-2 .. 10]
        float normalized = (rmsdB + 2.0f) / 11.0f;
        targetAmp = Math.max(0.22f, Math.min(1.0f, normalized));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        int count = BAR_COLORS.length;
        float barW = Math.max(3f, w / 11f);
        float gap = (w - barW * count) / (count - 1f);
        float cy = h * 0.5f;
        float radius = barW * 0.5f;

        for (int i = 0; i < count; i++) {
            paint.setColor(BAR_COLORS[i]);
            float barH = Math.max(barW * 1.4f, h * currentLevels[i]);
            float left = i * (barW + gap);
            rect.set(left, cy - barH * 0.5f, left + barW, cy + barH * 0.5f);
            canvas.drawRoundRect(rect, radius, radius, paint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        setActive(false);
        super.onDetachedFromWindow();
    }
}
