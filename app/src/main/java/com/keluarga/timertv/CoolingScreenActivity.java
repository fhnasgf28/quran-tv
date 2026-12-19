package com.keluarga.timertv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.keluarga.timertv.core.PixelDriftCalculator;

import java.util.Locale;

/**
 * Screen 05 Right: Ultra-Dark QLED Cooling / Night Auto-Standby Screen (#090908)
 * with 60-second Anti-Burn-In Pixel Drift.
 *
 * - Normal Cooling mode: holds FLAG_KEEP_SCREEN_ON for 15-min dim rest & resets session when done.
 * - Night Auto-Standby mode (EXTRA_STANDBY_MODE=true): intentionally omits FLAG_KEEP_SCREEN_ON,
 *   pauses background media immediately, and arms StandbyController so Android TV enters real
 *   hardware standby cleanly without root or AccessibilityService.
 */
public final class CoolingScreenActivity extends Activity {
    public static final String EXTRA_STANDBY_MODE = "standby_mode";
    public static final String EXTRA_STANDBY_REASON = "standby_reason";
    public static final String REASON_SLEEP_TIMER = "sleep_timer";
    public static final String REASON_AUTO_STANDBY = "auto_standby";
    public static final String REASON_MANUAL = "manual";
    public static final String REASON_NIGHT = "night";
    private static final int TOTAL_COOLING_SECONDS = 15 * 60;
    private static final int FAST_STANDBY_SECONDS = StandbyController.FAST_STANDBY_TIMEOUT_MS / 1000;

    private boolean standbyMode;
    private boolean fastStandbyArmed;
    private TimerPrefs prefs;

    private LinearLayout driftBlock;
    private TextView tvTag;
    private TextView tvCountdown;
    private View progressFill;
    private int trackWidthPx;
    private int totalSeconds = TOTAL_COOLING_SECONDS;
    private int remainingSeconds = TOTAL_COOLING_SECONDS;
    private int elapsedMinutes = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable secondTick = new Runnable() {
        @Override
        public void run() {
            if (remainingSeconds > 0) {
                remainingSeconds--;
                updateCountdownUi();
                int minsPassed = (totalSeconds - remainingSeconds) / 60;
                if (minsPassed != elapsedMinutes) {
                    elapsedMinutes = minsPassed;
                    applyPixelDrift(elapsedMinutes);
                }
                handler.postDelayed(this, 1000L);
            } else {
                if (standbyMode) {
                    tvTag.setText("Memasuki mode standby TV...");
                    tvCountdown.setText("00:00");
                } else {
                    onCoolingFinished();
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new TimerPrefs(this);
        standbyMode = getIntent().getBooleanExtra(EXTRA_STANDBY_MODE, false);

        if (standbyMode) {
            // Do NOT hold FLAG_KEEP_SCREEN_ON so PowerManagerService puts TV into real standby.
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = 0.05f;
            getWindow().setAttributes(lp);
            fastStandbyArmed = StandbyController.armFastStandby(this, prefs);
            totalSeconds = fastStandbyArmed ? FAST_STANDBY_SECONDS : TOTAL_COOLING_SECONDS;
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            totalSeconds = TOTAL_COOLING_SECONDS;
        }
        remainingSeconds = totalSeconds;
        TimerPalette.initFonts(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(TimerPalette.COOLING);

        driftBlock = new LinearLayout(this);
        driftBlock.setOrientation(LinearLayout.VERTICAL);
        driftBlock.setGravity(Gravity.CENTER_HORIZONTAL);
        driftBlock.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        String standbyReason = getIntent().getStringExtra(EXTRA_STANDBY_REASON);
        String standbyPrefix;
        if (REASON_SLEEP_TIMER.equals(standbyReason)) {
            standbyPrefix = "Sleep timer selesai";
        } else if (REASON_AUTO_STANDBY.equals(standbyReason)) {
            standbyPrefix = "Tidak ada respon";
        } else if (REASON_MANUAL.equals(standbyReason)) {
            standbyPrefix = "Mode standby TV";
        } else {
            standbyPrefix = "Mode standby jam malam";
        }

        tvTag = new TextView(this);
        tvTag.setText(standbyMode
                ? (fastStandbyArmed
                ? standbyPrefix + "  ·  TV segera mati otomatis"
                : standbyPrefix + "  ·  Menunggu sleep sistem")
                : "Panel QLED beristirahat  ·  Pixel drift aktif");
        tvTag.setTextColor(standbyMode ? TimerPalette.AMBER : TimerPalette.INK_MUTED);
        tvTag.setTypeface(TimerPalette.sans(this));
        tvTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvTag.setGravity(Gravity.CENTER);
        driftBlock.addView(tvTag);

        tvCountdown = new TextView(this);
        tvCountdown.setTextColor(TimerPalette.COOL_DIM_INK);
        tvCountdown.setTypeface(TimerPalette.monoSemi(this));
        tvCountdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 48);
        tvCountdown.setGravity(Gravity.CENTER);
        tvCountdown.setPadding(0, TimerPalette.dp(this, 8), 0, TimerPalette.dp(this, 14));
        driftBlock.addView(tvCountdown);

        trackWidthPx = TimerPalette.dp(this, 160);
        FrameLayout track = new FrameLayout(this);
        track.setBackground(TimerPalette.box(Color.parseColor("#22211E"), Color.TRANSPARENT, 0, TimerPalette.dp(this, 1)));
        track.setLayoutParams(new LinearLayout.LayoutParams(trackWidthPx, TimerPalette.dp(this, 2)));
        progressFill = new View(this);
        progressFill.setBackground(TimerPalette.box(TimerPalette.AMBER, Color.TRANSPARENT, 0, TimerPalette.dp(this, 1)));
        track.addView(progressFill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        driftBlock.addView(track);

        root.addView(driftBlock);

        TextView tvFoot = new TextView(this);
        tvFoot.setText(standbyMode
                ? "Tekan tombol apa saja di remote untuk membatalkan standby"
                : "Power untuk matikan TV  ·  Kembali untuk lanjut");
        tvFoot.setTextColor(TimerPalette.INK_MUTED);
        tvFoot.setTypeface(TimerPalette.sans(this));
        tvFoot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvFoot.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        flp.bottomMargin = TimerPalette.dp(this, 28);
        root.addView(tvFoot, flp);

        setContentView(root);
        updateCountdownUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        TimerMonitorService.onOwnActivityResumed();
        handler.removeCallbacks(secondTick);
        handler.postDelayed(secondTick, 1000L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        TimerMonitorService.onOwnActivityPaused();
        handler.removeCallbacks(secondTick);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (standbyMode) {
            // Either TV entered real hardware standby or user navigated away: always restore timeouts & close cleanly.
            StandbyController.restoreIfArmed(this, prefs);
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        if (standbyMode) {
            StandbyController.restoreIfArmed(this, prefs);
        }
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (standbyMode && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            if (code != KeyEvent.KEYCODE_POWER && code != KeyEvent.KEYCODE_SLEEP) {
                StandbyController.restoreIfArmed(this, prefs);
                finish();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void updateCountdownUi() {
        int m = remainingSeconds / 60;
        int s = remainingSeconds % 60;
        tvCountdown.setText(String.format(Locale.US, "%02d:%02d", m, s));

        float done = (totalSeconds - remainingSeconds) / (float) Math.max(1, totalSeconds);
        ViewGroup.LayoutParams lp = progressFill.getLayoutParams();
        lp.width = Math.max(TimerPalette.dp(this, 2), Math.round(trackWidthPx * done));
        progressFill.setLayoutParams(lp);
    }

    private void applyPixelDrift(int minuteIndex) {
        int maxPx = TimerPalette.dp(this, 18);
        int[] offset = PixelDriftCalculator.offsetForMinute(minuteIndex, maxPx);
        driftBlock.animate()
                .translationX(offset[0])
                .translationY(offset[1])
                .setDuration(900L)
                .start();
    }

    private void onCoolingFinished() {
        tvTag.setText("Sesi ter-reset · TV siap digunakan kembali");
        tvTag.setTextColor(TimerPalette.AMBER);
        Intent i = new Intent(this, TimerMonitorService.class);
        i.setAction(TimerMonitorService.ACTION_COOLING_DONE);
        i.putExtra(TimerMonitorService.EXTRA_COOLED_MIN, TOTAL_COOLING_SECONDS / 60);
        TimerMonitorService.sendAction(this, i);
    }
}
