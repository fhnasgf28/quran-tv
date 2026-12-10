package com.keluarga.qurantv;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class LongAyahScrollHelperTest {
    private static final int VIEWPORT = 840;   // ~420dp on 1080p xhdpi TV
    private static final int MARGIN = 32;      // ~16dp
    private static final int TOLERANCE = 16;   // ~8dp

    @Test
    public void shortFullyVisibleAyahMovesImmediatelyToAdjacentAyah() {
        // Ayah sits comfortably inside viewport [40 .. 320]
        LongAyahScrollHelper.Decision down = LongAyahScrollHelper.onDpadDown(40, 320, VIEWPORT, MARGIN, TOLERANCE);
        assertEquals(LongAyahScrollHelper.Action.MOVE_NEXT, down.action);
        assertEquals(0, down.scrollDeltaPx);

        LongAyahScrollHelper.Decision up = LongAyahScrollHelper.onDpadUp(40, 320, VIEWPORT, MARGIN, TOLERANCE);
        assertEquals(LongAyahScrollHelper.Action.MOVE_PREV, up.action);
        assertEquals(0, up.scrollDeltaPx);
    }

    @Test
    public void tallAyahStepsDownWithReadingOverlapBeforeMovingToNextAyah() {
        // Very tall ayah (e.g. Al-Baqarah 282 = 1600px) starting at top=32, bottom=1632
        int top = 32;
        int bottom = 1632;

        // Press 1: scrolls down ~55% of viewport (462px), stays on same ayah
        LongAyahScrollHelper.Decision d1 = LongAyahScrollHelper.onDpadDown(top, bottom, VIEWPORT, MARGIN, TOLERANCE);
        assertEquals(LongAyahScrollHelper.Action.SCROLL_WITHIN, d1.action);
        assertEquals(462, d1.scrollDeltaPx);
        top -= d1.scrollDeltaPx;
        bottom -= d1.scrollDeltaPx;
        assertTrue("Still has hidden lines below", LongAyahScrollHelper.hasHiddenBelow(bottom, VIEWPORT, MARGIN, TOLERANCE));

        // Press 2: remaining hiddenBelow = 1170 - 808 = 362px (<= 72% threshold) -> snaps cleanly to end
        LongAyahScrollHelper.Decision d2 = LongAyahScrollHelper.onDpadDown(top, bottom, VIEWPORT, MARGIN, TOLERANCE);
        assertEquals(LongAyahScrollHelper.Action.SCROLL_WITHIN, d2.action);
        assertEquals(362, d2.scrollDeltaPx);
        top -= d2.scrollDeltaPx;
        bottom -= d2.scrollDeltaPx;
        assertEquals(VIEWPORT - MARGIN, bottom);
        assertFalse("Bottom is now fully visible", LongAyahScrollHelper.hasHiddenBelow(bottom, VIEWPORT, MARGIN, TOLERANCE));

        // Press 3: bottom fully visible -> moves cleanly to next ayah
        LongAyahScrollHelper.Decision d3 = LongAyahScrollHelper.onDpadDown(top, bottom, VIEWPORT, MARGIN, TOLERANCE);
        assertEquals(LongAyahScrollHelper.Action.MOVE_NEXT, d3.action);
    }

    @Test
    public void tallAyahStepsUpWithReadingOverlapBeforeMovingToPreviousAyah() {
        // Scrolled to bottom of 1600px ayah: top = -792, bottom = 808
        int top = -792;
        int bottom = 808;

        // Press UP #1: hiddenAbove = 32 - (-792) = 824px -> scrolls up by -462px
        LongAyahScrollHelper.Decision u1 = LongAyahScrollHelper.onDpadUp(top, bottom, VIEWPORT, MARGIN, TOLERANCE);
        assertEquals(LongAyahScrollHelper.Action.SCROLL_WITHIN, u1.action);
        assertEquals(-462, u1.scrollDeltaPx);
        top -= u1.scrollDeltaPx;
        bottom -= u1.scrollDeltaPx;

        // Press UP #2: remaining hiddenAbove = 32 - (-330) = 362px -> snaps cleanly to top=32
        LongAyahScrollHelper.Decision u2 = LongAyahScrollHelper.onDpadUp(top, bottom, VIEWPORT, MARGIN, TOLERANCE);
        assertEquals(LongAyahScrollHelper.Action.SCROLL_WITHIN, u2.action);
        assertEquals(-362, u2.scrollDeltaPx);
        top -= u2.scrollDeltaPx;
        assertEquals(MARGIN, top);

        // Press UP #3: top is now visible -> moves to previous ayah
        LongAyahScrollHelper.Decision u3 = LongAyahScrollHelper.onDpadUp(top, bottom, VIEWPORT, MARGIN, TOLERANCE);
        assertEquals(LongAyahScrollHelper.Action.MOVE_PREV, u3.action);
    }

    @Test
    public void smallTrailingSliverSnapsInOnePressInsteadOfExtraClick() {
        // Hidden below is 560px (between 55% = 462px and 72% = 604px) -> snaps in 1 press
        int bottom = (VIEWPORT - MARGIN) + 560;
        LongAyahScrollHelper.Decision d = LongAyahScrollHelper.onDpadDown(0, bottom, VIEWPORT, MARGIN, TOLERANCE);
        assertEquals(LongAyahScrollHelper.Action.SCROLL_WITHIN, d.action);
        assertEquals(560, d.scrollDeltaPx);
    }

    @Test
    public void tallAyahAlignmentTargetShowsTopWhenEnteringFromAboveAndBottomWhenEnteringFromBelow() {
        // Entering 1600px ayah from above: offset = +MARGIN (show opening Arabic line first)
        assertEquals(MARGIN, LongAyahScrollHelper.targetOffsetForFocus(1600, VIEWPORT, MARGIN, true));

        // Entering 1600px ayah from below (pressing UP): offset = (VIEWPORT - MARGIN) - 1600 = -792 (show closing line first)
        assertEquals((VIEWPORT - MARGIN) - 1600,
                LongAyahScrollHelper.targetOffsetForFocus(1600, VIEWPORT, MARGIN, false));

        // Entering 300px short ayah from above: fits completely, offset = +MARGIN
        assertEquals(MARGIN, LongAyahScrollHelper.targetOffsetForFocus(300, VIEWPORT, MARGIN, true));
    }
}
