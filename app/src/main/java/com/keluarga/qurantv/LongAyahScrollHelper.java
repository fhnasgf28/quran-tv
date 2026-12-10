package com.keluarga.qurantv;

/**
 * Pure JVM decision logic for step-by-step D-pad scrolling inside tall Quran ayahs
 * (e.g. Al-Baqarah 282) so long Arabic text is never skipped or cut off on TV.
 */
public final class LongAyahScrollHelper {
    public enum Action {
        SCROLL_WITHIN,
        MOVE_NEXT,
        MOVE_PREV
    }

    public static final class Decision {
        public final Action action;
        public final int scrollDeltaPx;

        public Decision(Action action, int scrollDeltaPx) {
            this.action = action;
            this.scrollDeltaPx = scrollDeltaPx;
        }
    }

    private static final float STEP_RATIO = 0.55f;
    private static final float SNAP_END_RATIO = 0.72f;

    private LongAyahScrollHelper() {}

    public static boolean hasHiddenBelow(int viewBottomPx, int viewportHeightPx,
                                         int edgeMarginPx, int tolerancePx) {
        if (viewportHeightPx <= 0) return false;
        int hiddenBelow = viewBottomPx - (viewportHeightPx - edgeMarginPx);
        return hiddenBelow > tolerancePx;
    }

    public static boolean hasHiddenAbove(int viewTopPx, int edgeMarginPx, int tolerancePx) {
        int hiddenAbove = edgeMarginPx - viewTopPx;
        return hiddenAbove > tolerancePx;
    }

    public static Decision onDpadDown(int viewTopPx, int viewBottomPx,
                                      int viewportHeightPx, int edgeMarginPx, int tolerancePx) {
        if (viewportHeightPx <= 0) {
            return new Decision(Action.MOVE_NEXT, 0);
        }
        int hiddenBelow = viewBottomPx - (viewportHeightPx - edgeMarginPx);
        if (hiddenBelow <= tolerancePx) {
            return new Decision(Action.MOVE_NEXT, 0);
        }
        int snapThreshold = Math.round(viewportHeightPx * SNAP_END_RATIO);
        int step = Math.max(1, Math.round(viewportHeightPx * STEP_RATIO));
        int delta = (hiddenBelow <= snapThreshold) ? hiddenBelow : Math.min(hiddenBelow, step);
        return new Decision(Action.SCROLL_WITHIN, Math.max(1, delta));
    }

    public static Decision onDpadUp(int viewTopPx, int viewBottomPx,
                                    int viewportHeightPx, int edgeMarginPx, int tolerancePx) {
        if (viewportHeightPx <= 0) {
            return new Decision(Action.MOVE_PREV, 0);
        }
        int hiddenAbove = edgeMarginPx - viewTopPx;
        if (hiddenAbove <= tolerancePx) {
            return new Decision(Action.MOVE_PREV, 0);
        }
        int snapThreshold = Math.round(viewportHeightPx * SNAP_END_RATIO);
        int step = Math.max(1, Math.round(viewportHeightPx * STEP_RATIO));
        int delta = (hiddenAbove <= snapThreshold) ? hiddenAbove : Math.min(hiddenAbove, step);
        return new Decision(Action.SCROLL_WITHIN, -Math.max(1, delta));
    }

    /**
     * Computes ideal LinearLayoutManager top offset when focusing an ayah card:
     * - Entering from above (or short ayah): align TOP to edgeMarginPx so opening Arabic lines show first.
     * - Entering a tall ayah from below (DPAD_UP): align BOTTOM to (viewportHeightPx - edgeMarginPx)
     *   so user reads smoothly upward from the end of that ayah.
     */
    public static int targetOffsetForFocus(int viewHeightPx, int viewportHeightPx,
                                           int edgeMarginPx, boolean enteringFromAbove) {
        int usableHeight = Math.max(1, viewportHeightPx - 2 * edgeMarginPx);
        if (enteringFromAbove || viewHeightPx <= usableHeight) {
            return edgeMarginPx;
        }
        return (viewportHeightPx - edgeMarginPx) - viewHeightPx;
    }
}
