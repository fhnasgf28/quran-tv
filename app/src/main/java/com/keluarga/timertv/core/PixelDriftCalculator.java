package com.keluarga.timertv.core;

/**
 * Deterministic safe-orbit pixel shift for Anti-Burn-In during QLED Cooling Screen mode.
 */
public final class PixelDriftCalculator {
    // 12-point gentle diamond/orbit pattern normalized to [-1.0 .. +1.0]
    private static final float[][] ORBIT = {
            { 0.00f,  0.00f},
            { 0.55f, -0.35f},
            { 0.90f,  0.20f},
            { 0.45f,  0.75f},
            {-0.15f,  0.90f},
            {-0.70f,  0.50f},
            {-0.95f, -0.10f},
            {-0.60f, -0.70f},
            {-0.05f, -0.90f},
            { 0.50f, -0.75f},
            { 0.80f, -0.15f},
            { 0.25f,  0.40f},
    };

    private PixelDriftCalculator() {}

    public static int[] offsetForMinute(int minuteIndex, int maxOffsetPx) {
        if (maxOffsetPx <= 0) {
            return new int[]{0, 0};
        }
        int idx = ((minuteIndex % ORBIT.length) + ORBIT.length) % ORBIT.length;
        int dx = Math.round(ORBIT[idx][0] * maxOffsetPx);
        int dy = Math.round(ORBIT[idx][1] * maxOffsetPx);
        dx = Math.max(-maxOffsetPx, Math.min(maxOffsetPx, dx));
        dy = Math.max(-maxOffsetPx, Math.min(maxOffsetPx, dy));
        return new int[]{dx, dy};
    }
}
