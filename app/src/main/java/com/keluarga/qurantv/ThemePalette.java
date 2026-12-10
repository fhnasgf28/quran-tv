package com.keluarga.qurantv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;

/**
 * Audited v2 eye-comfort color tokens (DESIGN.md) & cached Typefaces for 43" QLED Android TV.
 * Dark mode avoids pure #FFFFFF to prevent QLED halation; Light mode uses warm Mushaf paper (#F7F2E8).
 */
public final class ThemePalette {
    public final boolean dark;
    public final int canvas;
    public final int surface;
    public final int surfaceSoft;
    public final int surfaceFocus;
    public final int emeraldDeep;
    public final int primary;
    public final int accent;          // Focus border & active highlight (#59DFB9 dark / #00796B light)
    public final int accentTextOn;    // Text drawn on top of accent fill
    public final int gold;
    public final int arabicActive;
    public final int arabic;
    public final int arabicDim;
    public final int title;
    public final int bodyActive;
    public final int body;
    public final int latinActive;
    public final int latin;
    public final int muted;
    public final int border;
    public final int borderAccent;
    public final int badgeBg;
    public final int badgeBorder;
    public final int modalOverlay;
    public final int modalCard;

    private static Typeface sLpmq;
    private static Typeface sAref;
    private static Typeface sArefBold;
    private static Typeface sInter;
    private static Typeface sInterSemi;
    private static Typeface sInterBold;

    private ThemePalette(boolean dark) {
        this.dark = dark;
        if (dark) {
            canvas = Color.parseColor("#0C1110");
            surface = Color.parseColor("#141A18");
            surfaceSoft = Color.parseColor("#18211E");
            surfaceFocus = Color.parseColor("#112420");
            emeraldDeep = Color.parseColor("#0D2420");
            primary = Color.parseColor("#00796B");
            accent = Color.parseColor("#59DFB9");
            accentTextOn = Color.parseColor("#082420");
            gold = Color.parseColor("#E2C58B");
            arabicActive = Color.parseColor("#F5F2EA");
            arabic = Color.parseColor("#EBE8DF");
            arabicDim = Color.parseColor("#A4AEAA");
            title = Color.parseColor("#F2EFE7");
            bodyActive = Color.parseColor("#E6ECEA");
            body = Color.parseColor("#C9D1CE");
            latinActive = Color.parseColor("#59DFB9");
            latin = Color.parseColor("#6ED8BA");
            muted = Color.parseColor("#92A49F");
            border = Color.parseColor("#23302C");
            borderAccent = Color.parseColor("#246156");
            badgeBg = Color.parseColor("#102420");
            badgeBorder = Color.parseColor("#1E3D37");
            modalOverlay = Color.parseColor("#CC060908");
            modalCard = Color.parseColor("#121917");
        } else {
            canvas = Color.parseColor("#F7F2E8");
            surface = Color.parseColor("#FFFDF8");
            surfaceSoft = Color.parseColor("#F4EFE5");
            surfaceFocus = Color.parseColor("#EFF8F6");
            emeraldDeep = Color.parseColor("#E6F3F0");
            primary = Color.parseColor("#00796B");
            accent = Color.parseColor("#00796B");
            accentTextOn = Color.parseColor("#FFFDF8");
            gold = Color.parseColor("#8A5A2B");
            arabicActive = Color.parseColor("#141210");
            arabic = Color.parseColor("#1F1D1A");
            arabicDim = Color.parseColor("#6D665D");
            title = Color.parseColor("#1F1D1A");
            bodyActive = Color.parseColor("#24201B");
            body = Color.parseColor("#464038");
            latinActive = Color.parseColor("#00695C");
            latin = Color.parseColor("#00796B");
            muted = Color.parseColor("#665E54");
            border = Color.parseColor("#E5DDD0");
            borderAccent = Color.parseColor("#9BD1C8");
            badgeBg = Color.parseColor("#E6F3F0");
            badgeBorder = Color.parseColor("#B8DBD5");
            modalOverlay = Color.parseColor("#B8141210");
            modalCard = Color.parseColor("#FFFDF8");
        }
    }

    public static ThemePalette of(boolean dark) {
        return new ThemePalette(dark);
    }

    public static void initFonts(Context ctx) {
        if (sLpmq != null) return;
        Context app = ctx.getApplicationContext();
        sLpmq = loadFont(app, "fonts/LPMQ-IsepMisbah.ttf", Typeface.SERIF);
        sAref = loadFont(app, "fonts/ArefRuqaa-Regular.ttf", Typeface.SERIF);
        sArefBold = loadFont(app, "fonts/ArefRuqaa-Bold.ttf", sAref);
        sInter = loadFont(app, "fonts/Inter-Regular.ttf", Typeface.SANS_SERIF);
        sInterSemi = loadFont(app, "fonts/Inter-SemiBold.ttf", Typeface.DEFAULT_BOLD);
        sInterBold = loadFont(app, "fonts/Inter-Bold.ttf", Typeface.DEFAULT_BOLD);
    }

    private static Typeface loadFont(Context ctx, String assetPath, Typeface fallback) {
        try {
            return Typeface.createFromAsset(ctx.getAssets(), assetPath);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    public static Typeface lpmq(Context ctx) { initFonts(ctx); return sLpmq; }
    public static Typeface aref(Context ctx) { initFonts(ctx); return sAref; }
    public static Typeface arefBold(Context ctx) { initFonts(ctx); return sArefBold; }
    public static Typeface inter(Context ctx) { initFonts(ctx); return sInter; }
    public static Typeface interSemi(Context ctx) { initFonts(ctx); return sInterSemi; }
    public static Typeface interBold(Context ctx) { initFonts(ctx); return sInterBold; }

    public static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable box(int fillColor, int strokeColor, int strokePx, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0 && strokeColor != Color.TRANSPARENT) {
            d.setStroke(strokePx, strokeColor);
        }
        return d;
    }

    /** Standard unmistakable 10-foot D-pad focus background (4px border on 1080p xhdpi = 2dp). */
    public static StateListDrawable focusableCard(Context ctx, int normalFill, int normalStroke,
                                                  int focusFill, int focusStroke, int radiusDp) {
        int r = dp(ctx, radiusDp);
        int swNormal = Math.max(1, dp(ctx, 1f));
        int swFocus = Math.max(3, dp(ctx, 2.2f));
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, box(focusFill, focusStroke, swFocus, r));
        sld.addState(new int[]{android.R.attr.state_selected}, box(focusFill, focusStroke, swFocus, r));
        sld.addState(new int[]{android.R.attr.state_pressed}, box(focusFill, focusStroke, swFocus, r));
        sld.addState(new int[]{}, box(normalFill, normalStroke, swNormal, r));
        return sld;
    }

    public static StateListDrawable focusablePill(Context ctx, int normalFill, int normalStroke,
                                                  int focusFill, int focusStroke) {
        return focusableCard(ctx, normalFill, normalStroke, focusFill, focusStroke, 28);
    }

    private static final char[] ARABIC_DIGITS = {'٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩'};

    /** Formats genuine Mushaf Standar Indonesia end-of-ayah rosette rendered natively by LPMQ. */
    public static String endOfAyahRosette(int ayahNumber) {
        String s = String.valueOf(ayahNumber);
        StringBuilder sb = new StringBuilder();
        sb.append('\u00A0').append('\u06DD');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') sb.append(ARABIC_DIGITS[c - '0']);
        }
        return sb.toString();
    }
}
