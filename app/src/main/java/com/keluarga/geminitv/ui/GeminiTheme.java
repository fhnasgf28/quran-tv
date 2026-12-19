package com.keluarga.geminitv.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

/**
 * Exact Material 3 Dark Google Gemini design tokens matching gemini-tv-43inch.figcraft (v2).
 */
public final class GeminiTheme {

    public static final int BG_CANVAS = 0xFF131314;
    public static final int BG_SURFACE = 0xFF1E1F20;
    public static final int BG_SURFACE_HIGH = 0xFF282A2C;
    public static final int BG_SURFACE_CHIP = 0xFF1A1B1C;
    public static final int BG_ACTIVE_SIDEBAR = 0xFF202A3A;

    public static final int FOCUS_BLUE = 0xFFA8C7FA;
    public static final int ON_FOCUS_NAVY = 0xFF062E6F;

    public static final int INK_PRIMARY = 0xFFE3E3E3;
    public static final int INK_SOFT = 0xFFC4C7C5;
    public static final int INK_MUTED = 0xFF8E918F;

    public static final int LINE_SUBTLE = 0x14FFFFFF;
    public static final int LINE_DIVIDER = 0xFF2B2D2F;
    public static final int LINE_FOCUS_SUBTLE = 0x22A8C7FA;

    public static final int BRAND_BLUE = 0xFF4285F4;
    public static final int BRAND_VIOLET = 0xFF9B72CB;
    public static final int BRAND_ROSE = 0xFFD96570;
    public static final int ACCENT_MINT = 0xFF7FCFB8;
    public static final int ACCENT_ERROR = 0xFFF28B82;

    private static Typeface sMonoRegular;
    private static Typeface sMonoSemiBold;
    private static Typeface sSansRegular;
    private static Typeface sSansMedium;

    private GeminiTheme() {}

    public static int dp(Context ctx, float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }

    public static Typeface monoRegular(Context ctx) {
        if (sMonoRegular == null) {
            try {
                sMonoRegular = Typeface.createFromAsset(ctx.getAssets(), "fonts/JetBrainsMono-Regular.ttf");
            } catch (Exception e) {
                sMonoRegular = Typeface.MONOSPACE;
            }
        }
        return sMonoRegular;
    }

    public static Typeface monoSemiBold(Context ctx) {
        if (sMonoSemiBold == null) {
            try {
                sMonoSemiBold = Typeface.createFromAsset(ctx.getAssets(), "fonts/JetBrainsMono-SemiBold.ttf");
            } catch (Exception e) {
                sMonoSemiBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
            }
        }
        return sMonoSemiBold;
    }

    public static Typeface sansRegular() {
        if (sSansRegular == null) {
            sSansRegular = Typeface.create("sans-serif", Typeface.NORMAL);
        }
        return sSansRegular;
    }

    public static Typeface sansMedium() {
        if (sSansMedium == null) {
            sSansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        }
        return sSansMedium;
    }

    public static GradientDrawable roundedRect(Context ctx, int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(ctx, radiusDp));
        if (strokeColor != 0) {
            gd.setStroke(Math.max(1, dp(ctx, 1)), strokeColor);
        }
        return gd;
    }

    public static Drawable focusablePillDrawable(
            Context ctx, int normalFill, int normalStroke, int focusFill, float radiusDp) {
        StateListDrawable sld = new StateListDrawable();
        GradientDrawable focused = roundedRect(ctx, focusFill, 0, radiusDp);
        GradientDrawable normal = roundedRect(ctx, normalFill, normalStroke, radiusDp);
        sld.addState(new int[] { android.R.attr.state_focused }, focused);
        sld.addState(new int[] { android.R.attr.state_pressed }, focused);
        sld.addState(new int[] {}, normal);
        return sld;
    }

    public static Drawable focusableCardDrawable(Context ctx, int normalFill, float radiusDp) {
        StateListDrawable sld = new StateListDrawable();
        GradientDrawable focused = new GradientDrawable();
        focused.setShape(GradientDrawable.RECTANGLE);
        focused.setColor(BG_SURFACE_HIGH);
        focused.setCornerRadius(dp(ctx, radiusDp));
        focused.setStroke(dp(ctx, 2), FOCUS_BLUE);

        GradientDrawable normal = roundedRect(ctx, normalFill, LINE_SUBTLE, radiusDp);
        sld.addState(new int[] { android.R.attr.state_focused }, focused);
        sld.addState(new int[] { android.R.attr.state_pressed }, focused);
        sld.addState(new int[] {}, normal);
        return sld;
    }

    public static ColorStateList focusableTextColors(int normalColor, int focusedColor) {
        int[][] states = new int[][] {
                new int[] { android.R.attr.state_focused },
                new int[] { android.R.attr.state_pressed },
                new int[] {}
        };
        int[] colors = new int[] { focusedColor, focusedColor, normalColor };
        return new ColorStateList(states, colors);
    }

    public static TextView createPillButton(Context ctx, String text, boolean prominentDefault) {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btn.setTypeface(sansMedium());
        btn.setGravity(Gravity.CENTER);
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setSingleLine(true);
        int ph = dp(ctx, 18);
        int pv = dp(ctx, 9);
        btn.setPadding(ph, pv, ph, pv);
        if (prominentDefault) {
            btn.setBackground(focusablePillDrawable(ctx, 0xFF283548, LINE_FOCUS_SUBTLE, FOCUS_BLUE, 24f));
            btn.setTextColor(focusableTextColors(FOCUS_BLUE, ON_FOCUS_NAVY));
        } else {
            btn.setBackground(focusablePillDrawable(ctx, BG_SURFACE_HIGH, LINE_SUBTLE, FOCUS_BLUE, 24f));
            btn.setTextColor(focusableTextColors(INK_PRIMARY, ON_FOCUS_NAVY));
        }
        return btn;
    }

    public static TextView createSmallChipButton(Context ctx, String text) {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        btn.setTypeface(sansRegular());
        btn.setGravity(Gravity.CENTER);
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setSingleLine(true);
        btn.setPadding(dp(ctx, 14), dp(ctx, 7), dp(ctx, 14), dp(ctx, 7));
        btn.setBackground(focusablePillDrawable(ctx, BG_SURFACE, LINE_SUBTLE, FOCUS_BLUE, 18f));
        btn.setTextColor(focusableTextColors(INK_SOFT, ON_FOCUS_NAVY));
        return btn;
    }
}
