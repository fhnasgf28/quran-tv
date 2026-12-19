package com.keluarga.timertv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.keluarga.timertv.core.TimerConfig;
import com.keluarga.timertv.core.TimerEngine;
import com.keluarga.timertv.core.TimerState;

/**
 * Manages WindowManager system overlays faithfully matching FigCraft v3:
 * - Screen 01: Stage 1 non-focusable corner banner (auto-dismisses in 10s, hardware scaleX).
 * - Screen 02: Stage 2 focusable Rest dialog (hairline stat strip + tvOS solid buttons).
 * - Screen 03: Thermal Alert focusable dialog (Priority #1, never clobbered by Stage 1/2).
 */
public final class OverlayManager {
    public enum OverlayType {
        NONE,
        STAGE1,
        STAGE2,
        THERMAL
    }

    public interface Callback {
        void onRestSelected();
        void onSnoozeSelected();
        void onNightSnoozeSelected();
        void onStage2AutoStandby();
        void onNightAutoStandby();
        void onThermalRestSelected();
        void onThermalDeferSelected();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private View activeOverlay;
    private View activeProgressFill;
    private OverlayType activeType = OverlayType.NONE;
    private Runnable dismissTask;
    private Runnable countdownTask;

    public OverlayManager(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.wm = (WindowManager) this.ctx.getSystemService(Context.WINDOW_SERVICE);
        TimerPalette.initFonts(this.ctx);
    }

    public boolean canDrawOverlays() {
        try {
            return Settings.canDrawOverlays(ctx);
        } catch (Exception ignored) {
            return false;
        }
    }

    public OverlayType getActiveType() {
        return activeType;
    }

    public void dismiss() {
        if (dismissTask != null) {
            handler.removeCallbacks(dismissTask);
            dismissTask = null;
        }
        if (countdownTask != null) {
            handler.removeCallbacks(countdownTask);
            countdownTask = null;
        }
        if (activeProgressFill != null) {
            activeProgressFill.animate().cancel();
            activeProgressFill = null;
        }
        if (activeOverlay != null && wm != null) {
            try {
                wm.removeViewImmediate(activeOverlay);
            } catch (Exception ignored) {
            }
            activeOverlay = null;
        }
        activeType = OverlayType.NONE;
    }

    /** Screen 01: Compact Braun corner toast. NEVER steals remote focus or clobbers Stage 2/Thermal. */
    public boolean showStage1Banner(int sessionMin, boolean forcePreview) {
        return showCornerBanner(
                TimerEngine.formatHm(sessionMin),
                "Timer TV",
                "Layar mulai hangat. Siapkan jeda sebentar.",
                forcePreview);
    }

    /** Soft 1-minute warning banner before Sleep Timer triggers direct TV standby. */
    public boolean showSleepTimerWarningBanner(int remainMin, boolean forcePreview) {
        int m = Math.max(1, remainMin);
        return showCornerBanner(
                String.format(java.util.Locale.US, "%02d:00", m),
                "Sleep Timer",
                "TV standby otomatis " + m + " menit lagi. Buka Timer TV untuk batal.",
                forcePreview);
    }

    private boolean showCornerBanner(String timeText, String brandText, String msgText, boolean forcePreview) {
        if (!canDrawOverlays() || wm == null) return false;
        if (!forcePreview && (activeType == OverlayType.THERMAL || activeType == OverlayType.STAGE2)) {
            return false;
        }
        dismiss();

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackground(TimerPalette.box(
                TimerPalette.SURFACE, TimerPalette.HAIRLINE_LIGHT,
                Math.max(1, TimerPalette.dp(ctx, 0.75f)), TimerPalette.dp(ctx, 6)));

        View amberBar = new View(ctx);
        amberBar.setBackgroundColor(TimerPalette.AMBER);
        card.addView(amberBar, new LinearLayout.LayoutParams(
                TimerPalette.dp(ctx, 2.5f), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(TimerPalette.dp(ctx, 14), TimerPalette.dp(ctx, 11),
                TimerPalette.dp(ctx, 14), TimerPalette.dp(ctx, 10));
        body.setLayoutParams(new LinearLayout.LayoutParams(
                TimerPalette.dp(ctx, 272), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTime = new TextView(ctx);
        tvTime.setText(timeText);
        tvTime.setTextColor(TimerPalette.AMBER);
        tvTime.setTypeface(TimerPalette.monoSemi(ctx));
        tvTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        tvTime.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topRow.addView(tvTime);

        TextView tvBrand = new TextView(ctx);
        tvBrand.setText(brandText);
        tvBrand.setTextColor(TimerPalette.INK_MUTED);
        tvBrand.setTypeface(TimerPalette.sans(ctx));
        tvBrand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        topRow.addView(tvBrand);
        body.addView(topRow);

        TextView tvMsg = new TextView(ctx);
        tvMsg.setText(msgText);
        tvMsg.setTextColor(TimerPalette.INK);
        tvMsg.setTypeface(TimerPalette.sans(ctx));
        tvMsg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvMsg.setPadding(0, TimerPalette.dp(ctx, 4), 0, TimerPalette.dp(ctx, 8));
        body.addView(tvMsg);

        // 10-second GPU-accelerated shrink progress bar (immune to wall-clock jumps)
        final int trackW = TimerPalette.dp(ctx, 244);
        FrameLayout track = new FrameLayout(ctx);
        track.setBackground(TimerPalette.box(TimerPalette.LINE, Color.TRANSPARENT, 0, TimerPalette.dp(ctx, 1)));
        track.setLayoutParams(new LinearLayout.LayoutParams(trackW, TimerPalette.dp(ctx, 2)));
        final View fill = new View(ctx);
        fill.setBackground(TimerPalette.box(TimerPalette.AMBER, Color.TRANSPARENT, 0, TimerPalette.dp(ctx, 1)));
        fill.setPivotX(0f);
        fill.setScaleX(1f);
        track.addView(fill, new FrameLayout.LayoutParams(trackW, ViewGroup.LayoutParams.MATCH_PARENT));
        body.addView(track);

        card.addView(body);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = TimerPalette.dp(ctx, 36);
        lp.y = TimerPalette.dp(ctx, 28);

        try {
            wm.addView(card, lp);
            activeOverlay = card;
            activeProgressFill = fill;
            activeType = OverlayType.STAGE1;
        } catch (Exception ignored) {
            return false;
        }

        final long durationMs = 10_000L;
        fill.post(() -> {
            if (activeOverlay == card) {
                fill.setPivotX(0f);
                fill.animate()
                        .scaleX(0f)
                        .setDuration(durationMs)
                        .setInterpolator(new LinearInterpolator())
                        .start();
            }
        });
        dismissTask = this::dismiss;
        handler.postDelayed(dismissTask, durationMs);
        return true;
    }

    /** Screen 02: Polite Stage 2 / Night Mode Rest Dialog (takes D-pad focus cleanly). */
    public boolean showStage2Dialog(TimerState state, TimerConfig cfg, boolean isWeekend,
                                    Callback cb, boolean forcePreview) {
        return showStage2Dialog(state, cfg, isWeekend, cb, forcePreview, false);
    }

    public boolean showStage2Dialog(TimerState state, TimerConfig cfg, boolean isWeekend,
                                    Callback cb, boolean forcePreview, boolean nightAutoStandby) {
        if (!canDrawOverlays() || wm == null) return false;
        if (!forcePreview && (activeType == OverlayType.THERMAL || activeType == OverlayType.STAGE2)) {
            return false;
        }
        dismiss();

        final int totalCountdownSec = TimerEngine.autoStandbySecondsForDialog(cfg, nightAutoStandby);
        final boolean hasAutoStandby = totalCountdownSec > 0;
        final int[] remainSec = {totalCountdownSec};

        FrameLayout scrim = new FrameLayout(ctx) {
            private boolean backDown;

            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                int code = event.getKeyCode();
                if (hasAutoStandby && event.getAction() == KeyEvent.ACTION_DOWN
                        && (code == KeyEvent.KEYCODE_DPAD_LEFT
                        || code == KeyEvent.KEYCODE_DPAD_RIGHT
                        || code == KeyEvent.KEYCODE_DPAD_UP
                        || code == KeyEvent.KEYCODE_DPAD_DOWN)) {
                    // Reset countdown while user is actively navigating remote buttons.
                    remainSec[0] = totalCountdownSec;
                }
                if (code == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) backDown = true;
                        return true;
                    }
                    if (event.getAction() == KeyEvent.ACTION_UP && backDown) {
                        backDown = false;
                        // Back acts like Snooze so user never gets trapped (and never leaks ACTION_UP)
                        dismiss();
                        if (cb != null) {
                            if (nightAutoStandby) cb.onNightSnoozeSelected();
                            else cb.onSnoozeSelected();
                        }
                        return true;
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        scrim.setBackgroundColor(TimerPalette.SCRIM);

        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(TimerPalette.box(
                TimerPalette.SURFACE, TimerPalette.HAIRLINE_LIGHT,
                Math.max(1, TimerPalette.dp(ctx, 0.75f)), TimerPalette.dp(ctx, 8)));
        int pad = TimerPalette.dp(ctx, 32);
        panel.setPadding(pad, TimerPalette.dp(ctx, 26), pad, TimerPalette.dp(ctx, 24));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                TimerPalette.dp(ctx, 480), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        panel.setLayoutParams(plp);

        // Top subtle dot + brand
        LinearLayout topTag = new LinearLayout(ctx);
        topTag.setOrientation(LinearLayout.HORIZONTAL);
        topTag.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(ctx);
        dot.setBackground(TimerPalette.box(TimerPalette.AMBER, Color.TRANSPARENT, 0, TimerPalette.dp(ctx, 3)));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                TimerPalette.dp(ctx, 5), TimerPalette.dp(ctx, 5));
        dlp.rightMargin = TimerPalette.dp(ctx, 6);
        topTag.addView(dot, dlp);

        String nightTag = String.format(java.util.Locale.US,
                "Timer TV  ·  Jam malam (%02d:%02d - %02d:%02d)",
                Math.max(0, cfg.nightHour), Math.max(0, cfg.nightMin),
                Math.max(0, cfg.nightEndHour), Math.max(0, cfg.nightEndMin));
        TextView tvTag = new TextView(ctx);
        tvTag.setText(nightAutoStandby ? nightTag : "Timer TV");
        tvTag.setTextColor(nightAutoStandby ? TimerPalette.AMBER : TimerPalette.INK_SOFT);
        tvTag.setTypeface(nightAutoStandby ? TimerPalette.sansSemi(ctx) : TimerPalette.sans(ctx));
        tvTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        topTag.addView(tvTag);
        panel.addView(topTag);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(nightAutoStandby ? "Sudah masuk jam malam" : "Istirahatkan TV sebentar");
        tvTitle.setTextColor(TimerPalette.INK);
        tvTitle.setTypeface(TimerPalette.sansSemi(ctx));
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        tvTitle.setPadding(0, TimerPalette.dp(ctx, 10), 0, TimerPalette.dp(ctx, 6));
        panel.addView(tvTitle);

        int dailyLim = TimerEngine.effectiveDailyLimitMin(cfg, isWeekend);
        String autoNote = hasAutoStandby
                ? (" Jika tidak ada respon selama " + TimerEngine.formatHumanDuration(totalCountdownSec / 60)
                + ", TV otomatis masuk mode standby.")
                : "";
        String bodyMsg;
        if (nightAutoStandby) {
            bodyMsg = "Waktunya istirahat." + autoNote;
        } else if (state.snoozeCount >= 2) {
            bodyMsg = "TV sudah ditunda " + state.snoozeCount
                    + "× hari ini. Yuk istirahatkan layar sekitar 15 menit agar panel QLED tetap awet." + autoNote;
        } else if (dailyLim > 0 && state.dailyMin >= dailyLim) {
            bodyMsg = "Pemakaian hari ini mencapai batas " + TimerEngine.formatHumanDuration(dailyLim)
                    + "." + (hasAutoStandby ? autoNote : " Matikan TV sekitar 15 menit agar panel QLED tetap awet.");
        } else {
            bodyMsg = "Layar menyala " + TimerEngine.formatHumanDuration(state.sessionMin)
                    + " tanpa jeda." + (hasAutoStandby ? autoNote : " Matikan sekitar 15 menit agar panel QLED tetap awet.");
        }
        TextView tvBody = new TextView(ctx);
        tvBody.setText(bodyMsg);
        tvBody.setTextColor(TimerPalette.INK_SOFT);
        tvBody.setTypeface(TimerPalette.sans(ctx));
        tvBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvBody.setLineSpacing(TimerPalette.dp(ctx, 2), 1.3f);
        tvBody.setPadding(0, 0, 0, TimerPalette.dp(ctx, 18));
        panel.addView(tvBody);

        // Hairline 3-column stat strip (zero nested boxes)
        panel.addView(makeHairline());
        LinearLayout statRow = new LinearLayout(ctx);
        statRow.setOrientation(LinearLayout.HORIZONTAL);
        statRow.setPadding(0, TimerPalette.dp(ctx, 14), 0, TimerPalette.dp(ctx, 14));
        statRow.addView(makeInlineStat("Sesi nonstop", TimerEngine.formatHm(state.sessionMin), TimerPalette.AMBER, true));
        statRow.addView(makeVerticalDivider());
        String dailyLabel = dailyLim > 0 ? "Hari ini (kuota " + (dailyLim / 60) + "j)" : "Hari ini";
        statRow.addView(makeInlineStat(dailyLabel, TimerEngine.formatHm(state.dailyMin), TimerPalette.INK, true));
        statRow.addView(makeVerticalDivider());
        statRow.addView(makeInlineStat("Suhu chipset", TimerEngine.thermalLabelId(state.thermalStatus),
                state.thermalStatus >= TimerEngine.THERMAL_MODERATE ? TimerPalette.ALERT : TimerPalette.INK, false));
        panel.addView(statRow);
        panel.addView(makeHairline());

        // 2 clean side-by-side tvOS buttons: DEFAULT FOCUS on Tunda so reflexive OK never turns TV off!
        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = TimerPalette.dp(ctx, 22);
        btnRow.setLayoutParams(brLp);

        int effectiveSnooze = nightAutoStandby ? cfg.effectiveNightSnoozeMin() : cfg.snoozeMin;
        String snoozeText = TimerEngine.formatSnoozeLabel(effectiveSnooze);
        TextView btnSnooze = makeTvosButton("Tunda " + snoozeText, TimerPalette.INK, 1.25f);
        btnSnooze.setOnClickListener(v -> {
            dismiss();
            if (cb != null) {
                if (nightAutoStandby) cb.onNightSnoozeSelected();
                else cb.onSnoozeSelected();
            }
        });
        btnRow.addView(btnSnooze);

        View gap = new View(ctx);
        btnRow.addView(gap, new LinearLayout.LayoutParams(TimerPalette.dp(ctx, 12), 1));

        String restLabel = nightAutoStandby
                ? "Matikan TV sekarang"
                : (cfg.restActionCooling ? "Layar gelap 15 mnt" : "Matikan TV");
        TextView btnRest = makeTvosButton(restLabel, TimerPalette.INK, 1f);
        btnRest.setOnClickListener(v -> {
            dismiss();
            if (cb != null) {
                if (nightAutoStandby) cb.onNightAutoStandby();
                else cb.onRestSelected();
            }
        });
        btnRow.addView(btnRest);
        panel.addView(btnRow);

        String hintText = hasAutoStandby
                ? formatAutoStandbyCountdown(remainSec[0])
                : (cfg.restActionCooling
                ? "OK untuk tunda " + snoozeText + "  ·  Geser kanan untuk layar gelap 15 mnt"
                : "OK untuk tunda " + snoozeText + "  ·  Geser kanan untuk matikan TV");
        final TextView tvHint = new TextView(ctx);
        tvHint.setText(hintText);
        tvHint.setTextColor(hasAutoStandby ? TimerPalette.AMBER : TimerPalette.INK_MUTED);
        tvHint.setTypeface(hasAutoStandby ? TimerPalette.monoSemi(ctx) : TimerPalette.sans(ctx));
        tvHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvHint.setPadding(0, TimerPalette.dp(ctx, 14), 0, 0);
        panel.addView(tvHint);

        scrim.addView(panel);

        if (!attachFocusableOverlay(scrim, OverlayType.STAGE2)) return false;
        btnSnooze.post(btnSnooze::requestFocus);

        if (hasAutoStandby) {
            countdownTask = new Runnable() {
                @Override
                public void run() {
                    if (activeOverlay != scrim) return;
                    remainSec[0]--;
                    if (remainSec[0] <= 0) {
                        dismiss();
                        if (cb != null) {
                            if (nightAutoStandby) cb.onNightAutoStandby();
                            else cb.onStage2AutoStandby();
                        }
                        return;
                    }
                    tvHint.setText(formatAutoStandbyCountdown(remainSec[0]));
                    handler.postDelayed(this, 1000L);
                }
            };
            handler.postDelayed(countdownTask, 1000L);
        }
        return true;
    }

    private static String formatAutoStandbyCountdown(int sec) {
        int s = Math.max(0, sec);
        return String.format(java.util.Locale.US,
                "Standby otomatis dalam %02d:%02d  ·  Tekan tombol apa saja untuk batal",
                s / 60, s % 60);
    }

    /** Screen 03: Emergency Thermal Alert Dialog (Priority #1, skips duplicate rebuild while open). */
    public boolean showThermalAlert(TimerState state, TimerConfig cfg, boolean isWeekend,
                                    Callback cb, boolean forcePreview) {
        if (!canDrawOverlays() || wm == null) return false;
        if (!forcePreview && activeType == OverlayType.THERMAL) {
            return false;
        }
        dismiss();

        FrameLayout scrim = new FrameLayout(ctx) {
            private boolean backDown;

            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) backDown = true;
                        return true;
                    }
                    if (event.getAction() == KeyEvent.ACTION_UP && backDown) {
                        backDown = false;
                        dismiss();
                        if (cb != null) cb.onThermalDeferSelected();
                        return true;
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        scrim.setBackgroundColor(TimerPalette.SCRIM);

        LinearLayout outerCard = new LinearLayout(ctx);
        outerCard.setOrientation(LinearLayout.HORIZONTAL);
        outerCard.setBackground(TimerPalette.box(
                TimerPalette.SURFACE, TimerPalette.HAIRLINE_LIGHT,
                Math.max(1, TimerPalette.dp(ctx, 0.75f)), TimerPalette.dp(ctx, 8)));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                TimerPalette.dp(ctx, 480), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        outerCard.setLayoutParams(plp);

        View alertBar = new View(ctx);
        alertBar.setBackgroundColor(TimerPalette.ALERT);
        outerCard.addView(alertBar, new LinearLayout.LayoutParams(
                TimerPalette.dp(ctx, 3), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad = TimerPalette.dp(ctx, 30);
        panel.setPadding(pad, TimerPalette.dp(ctx, 26), pad, TimerPalette.dp(ctx, 24));
        panel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout topTag = new LinearLayout(ctx);
        topTag.setOrientation(LinearLayout.HORIZONTAL);
        topTag.setGravity(Gravity.CENTER_VERTICAL);
        View sq = new View(ctx);
        sq.setBackground(TimerPalette.box(TimerPalette.ALERT, Color.TRANSPARENT, 0, TimerPalette.dp(ctx, 1)));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                TimerPalette.dp(ctx, 6), TimerPalette.dp(ctx, 6));
        slp.rightMargin = TimerPalette.dp(ctx, 6);
        topTag.addView(sq, slp);

        TextView tvTag = new TextView(ctx);
        tvTag.setText("Peringatan suhu mesin");
        tvTag.setTextColor(TimerPalette.ALERT);
        tvTag.setTypeface(TimerPalette.sansSemi(ctx));
        tvTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        topTag.addView(tvTag);
        panel.addView(topTag);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText("Mesin TV mulai panas");
        tvTitle.setTextColor(TimerPalette.INK);
        tvTitle.setTypeface(TimerPalette.sansSemi(ctx));
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        tvTitle.setPadding(0, TimerPalette.dp(ctx, 10), 0, TimerPalette.dp(ctx, 6));
        panel.addView(tvTitle);

        TextView tvBody = new TextView(ctx);
        tvBody.setText("Matikan TV 15 sampai 20 menit dan pastikan sirkulasi udara di belakang layar tidak tertutup.");
        tvBody.setTextColor(TimerPalette.INK_SOFT);
        tvBody.setTypeface(TimerPalette.sans(ctx));
        tvBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvBody.setLineSpacing(TimerPalette.dp(ctx, 2), 1.3f);
        tvBody.setPadding(0, 0, 0, TimerPalette.dp(ctx, 18));
        panel.addView(tvBody);

        panel.addView(makeHairline());
        LinearLayout statRow = new LinearLayout(ctx);
        statRow.setOrientation(LinearLayout.HORIZONTAL);
        statRow.setPadding(0, TimerPalette.dp(ctx, 14), 0, TimerPalette.dp(ctx, 14));
        statRow.addView(makeInlineStat("Status termal Android", TimerEngine.thermalCode(state.thermalStatus), TimerPalette.ALERT, true));
        statRow.addView(makeVerticalDivider());
        int dailyLim = TimerEngine.effectiveDailyLimitMin(cfg, isWeekend);
        String dVal = TimerEngine.formatHm(state.dailyMin) + (dailyLim > 0 ? " / " + (dailyLim / 60) + "j" : "");
        statRow.addView(makeInlineStat("Nyala hari ini", dVal, TimerPalette.INK, true));
        panel.addView(statRow);
        panel.addView(makeHairline());

        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = TimerPalette.dp(ctx, 22);
        btnRow.setLayoutParams(brLp);

        TextView btnCool = makeTvosButton("Matikan TV sekarang", TimerPalette.ALERT, 1.25f);
        btnCool.setOnClickListener(v -> {
            dismiss();
            if (cb != null) cb.onThermalRestSelected();
        });
        btnRow.addView(btnCool);

        View gap = new View(ctx);
        btnRow.addView(gap, new LinearLayout.LayoutParams(TimerPalette.dp(ctx, 12), 1));

        TextView btnDefer = makeTvosButton("Tutup 15 menit", TimerPalette.INK, 1f);
        btnDefer.setOnClickListener(v -> {
            dismiss();
            if (cb != null) cb.onThermalDeferSelected();
        });
        btnRow.addView(btnDefer);
        panel.addView(btnRow);

        TextView tvHint = new TextView(ctx);
        tvHint.setText("Sensor memeriksa ulang otomatis setelah 15 menit");
        tvHint.setTextColor(TimerPalette.INK_MUTED);
        tvHint.setTypeface(TimerPalette.sans(ctx));
        tvHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvHint.setPadding(0, TimerPalette.dp(ctx, 14), 0, 0);
        panel.addView(tvHint);

        outerCard.addView(panel);
        scrim.addView(outerCard);

        if (!attachFocusableOverlay(scrim, OverlayType.THERMAL)) return false;
        btnCool.post(btnCool::requestFocus);
        return true;
    }

    private boolean attachFocusableOverlay(View root, OverlayType type) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        try {
            wm.addView(root, lp);
            activeOverlay = root;
            activeType = type;
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private View makeHairline() {
        View v = new View(ctx);
        v.setBackgroundColor(TimerPalette.LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, TimerPalette.dp(ctx, 0.75f))));
        return v;
    }

    private View makeVerticalDivider() {
        View v = new View(ctx);
        v.setBackgroundColor(TimerPalette.LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Math.max(1, TimerPalette.dp(ctx, 0.75f)), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.leftMargin = TimerPalette.dp(ctx, 12);
        lp.rightMargin = TimerPalette.dp(ctx, 14);
        v.setLayoutParams(lp);
        return v;
    }

    private View makeInlineStat(String label, String val, int valColor, boolean mono) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView l = new TextView(ctx);
        l.setText(label);
        l.setTextColor(TimerPalette.INK_MUTED);
        l.setTypeface(TimerPalette.sans(ctx));
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        col.addView(l);

        TextView v = new TextView(ctx);
        v.setText(val);
        v.setTextColor(valColor);
        v.setTypeface(mono ? TimerPalette.monoSemi(ctx) : TimerPalette.sansSemi(ctx));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        v.setPadding(0, TimerPalette.dp(ctx, 3), 0, 0);
        col.addView(v);
        return col;
    }

    private TextView makeTvosButton(String label, int focusFill, float weight) {
        TextView b = new TextView(ctx);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setClickable(true);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTypeface(TimerPalette.sans(ctx));
        b.setTextColor(TimerPalette.INK);
        b.setBackground(TimerPalette.tvosButtonBg(ctx, focusFill, 5));
        b.setLayoutParams(new LinearLayout.LayoutParams(0, TimerPalette.dp(ctx, 40), weight));
        b.setOnFocusChangeListener((v, hasFocus) -> {
            b.setTextColor(hasFocus ? TimerPalette.ON_INK : TimerPalette.INK);
            b.setTypeface(hasFocus ? TimerPalette.sansSemi(ctx) : TimerPalette.sans(ctx));
        });
        return b;
    }
}
