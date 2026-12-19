package com.keluarga.timertv.core;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class PixelDriftCalculatorTest {
    @Test
    public void offsetsAlwaysStayWithinSafeBoundsAndMoveEachMinute() {
        int maxPx = 32;
        int[] prev = null;
        for (int m = 0; m < 60; m++) {
            int[] cur = PixelDriftCalculator.offsetForMinute(m, maxPx);
            assertTrue("dx within bounds: " + cur[0], cur[0] >= -maxPx && cur[0] <= maxPx);
            assertTrue("dy within bounds: " + cur[1], cur[1] >= -maxPx && cur[1] <= maxPx);
            if (prev != null) {
                boolean same = (cur[0] == prev[0] && cur[1] == prev[1]);
                assertFalse("Adjacent minutes must shift position to prevent static burn-in", same);
            }
            prev = cur;
        }
    }

    @Test
    public void negativeMinuteAndZeroMaxDoNotThrow() {
        int[] z = PixelDriftCalculator.offsetForMinute(-5, 0);
        assertTrue(z[0] == 0 && z[1] == 0);
    }
}
