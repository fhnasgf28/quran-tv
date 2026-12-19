package com.keluarga.timertv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;

/**
 * Braun / Dieter Rams x Apple tvOS Warm Obsidian Monochrome tokens (DESIGN.md v3).
 */
public final class TimerPalette {
    public static final int CANVAS = Color.parseColor("#111110");
    public static final int COOLING = Color.parseColor("#090908");
    public static final int SURFACE = Color.parseColor("#181816");
    public static final int SURFACE_SUB = Color.parseColor("#21201D");
    public static final int SCRIM = Color.parseColor("#E00C0C0B");
    public static final int INK = Color.parseColor("#ECEAE4");
    public static final int ON_INK = Color.parseColor("#111110");
    public static final int INK_SOFT = Color.parseColor("#ABA79E");
    public static final int INK_MUTED = Color.parseColor("#8E8A82");
    public static final int LINE = Color.parseColor("#2A2926");
    public static final int HAIRLINE_LIGHT = Color.parseColor("#1AECEAE4");
    public static final int AMBER = Color.parseColor("#E08A3C");
    public static final int ALERT = Color.parseColor("#D95B4A");
    public static final int BAR_MUTED = Color.parseColor("#3D3B36");
    public static final int COOL_DIM_INK = Color.parseColor("#C8C5BC");

    private static Typeface sSans;
    private static Typeface sSansSemi;
    private static Typeface sMono;
    private static Typeface sMonoSemi;

    private TimerPalette() {}

    public static void initFonts(Context ctx) {
        if (sSans != null) return;
        Context app = ctx.getApplicationContext();
        sSans = load(app, "fonts/SpaceGrotesk-Regular.ttf", Typeface.SANS_SERIF);
        sSansSemi = load(app, "fonts/SpaceGrotesk-SemiBold.ttf", Typeface.DEFAULT_BOLD);
        sMono = load(app, "fonts/JetBrainsMono-Regular.ttf", Typeface.MONOSPACE);
        sMonoSemi = load(app, "fonts/JetBrainsMono-SemiBold.ttf", Typeface.MONOSPACE);
    }

    private static Typeface load(Context ctx, String path, Typeface fallback) {
        try {
            return Typeface.createFromAsset(ctx.getAssets(), path);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    public static Typeface sans(Context ctx) { initFonts(ctx); return sSans; }
    public static Typeface sansSemi(Context ctx) { initFonts(ctx); return sSansSemi; }
    public static Typeface mono(Context ctx) { initFonts(ctx); return sMono; }
    public static Typeface monoSemi(Context ctx) { initFonts(ctx); return sMonoSemi; }

    public static int dp(Context ctx, float dpVal) {
        return Math.round(dpVal * ctx.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable box(int fill, int stroke, int strokePx, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0 && stroke != Color.TRANSPARENT) {
            d.setStroke(strokePx, stroke);
        }
        return d;
    }

    /** Apple tvOS solid Warm Alabaster focus fill (#ECEAE4) or Terracotta alert focus fill. */
    public static StateListDrawable tvosButtonBg(Context ctx, int focusFill, int radiusDp) {
        int r = dp(ctx, radiusDp);
        int sw = Math.max(1, dp(ctx, 0.75f));
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, box(focusFill, Color.TRANSPARENT, 0, r));
        sld.addState(new int[]{android.R.attr.state_pressed}, box(focusFill, Color.TRANSPARENT, 0, r));
        sld.addState(new int[]{}, box(SURFACE_SUB, HAIRLINE_LIGHT, sw, r));
        return sld;
    }

    /** Hairline setting row that transforms cleanly into solid #ECEAE4 block on D-pad focus. */
    public static StateListDrawable tvosRowBg(Context ctx, int radiusDp) {
        int r = dp(ctx, radiusDp);
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, box(INK, Color.TRANSPARENT, 0, r));
        sld.addState(new int[]{android.R.attr.state_selected}, box(INK, Color.TRANSPARENT, 0, r));
        sld.addState(new int[]{}, box(Color.TRANSPARENT, Color.TRANSPARENT, 0, r));
        return sld;
    }
}
