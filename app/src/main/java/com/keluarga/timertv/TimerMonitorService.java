package com.keluarga.timertv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import com.keluarga.timertv.core.TimerConfig;
import com.keluarga.timertv.core.TimerEngine;
import com.keluarga.timertv.core.TimerState;

import java.util.Calendar;

/**
 * Lightweight offline foreground service tracking continuous TV screen-on duration,
 * daily usage (weekday/weekend), Android 14 thermal status (with 2-min debounce and
 * 15-min steady-state re-alert), and CleanYourTV live status updates.
 */
public final class TimerMonitorService extends Service {
    public static final String ACTION_STATE_CHANGED = "com.keluarga.timertv.STATE_CHANGED";
    public static final String ACTION_PREVIEW_STAGE1 = "com.keluarga.timertv.PREVIEW_STAGE1";
    public static final String ACTION_PREVIEW_STAGE2 = "com.keluarga.timertv.PREVIEW_STAGE2";
    public static final String ACTION_PREVIEW_NIGHT = "com.keluarga.timertv.PREVIEW_NIGHT";
    public static final String ACTION_PREVIEW_THERMAL = "com.keluarga.timertv.PREVIEW_THERMAL";
    public static final String ACTION_PREVIEW_SLEEP_WARN = "com.keluarga.timertv.PREVIEW_SLEEP_WARN";
    public static final String ACTION_SLEEP_TIMER_UPDATED = "com.keluarga.timertv.SLEEP_TIMER_UPDATED";
    public static final String ACTION_STANDBY_NOW = "com.keluarga.timertv.STANDBY_NOW";
    public static final String ACTION_COOLING_DONE = "com.keluarga.timertv.COOLING_DONE";
    public static final String EXTRA_COOLED_MIN = "cooled_min";

    private static final String CHANNEL_ID = "timer_tv_monitor";
    private static final int NOTIF_ID = 1043;
    private static final long TICK_INTERVAL_MS = 60_000L;
    private static final long THERMAL_DEBOUNCE_CHECK_MS = TimerEngine.THERMAL_DEBOUNCE_MS + 1_000L;

    /** In-process foreground counter for MainActivity & CoolingScreenActivity. */
    private static volatile int visibleOwnActivities = 0;

    public static void onOwnActivityResumed() {
        visibleOwnActivities++;
    }

    public static void onOwnActivityPaused() {
        visibleOwnActivities = Math.max(0, visibleOwnActivities - 1);
    }

    public static boolean isOwnUiVisible() {
        return visibleOwnActivities > 0;
    }

    private TimerPrefs prefs;
    private TimerState state;
    private OverlayManager overlays;
    private PowerManager powerManager;
    private Object thermalListener; // PowerManager.OnThermalStatusChangedListener (API 29+)
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean screenInteractive = true;
    private String cachedFgPkg = "";
    private long lastFgQueryMs = 0L;

    private final Runnable tickTask = new Runnable() {
        @Override
        public void run() {
            onMinuteTick();
            handler.postDelayed(this, TICK_INTERVAL_MS);
        }
    };

    private final Runnable thermalDebounceTask = () -> {
        if (!screenInteractive) return;
        int level = readCurrentThermalStatus();
        evaluateThermalAndAlert(level, System.currentTimeMillis());
    };

    private final Runnable sleepTimerTask = () -> {
        if (!screenInteractive) return;
        checkSleepTimerNow(System.currentTimeMillis());
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            long now = System.currentTimeMillis();
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                screenInteractive = false;
                handler.removeCallbacks(thermalDebounceTask);
                handler.removeCallbacks(sleepTimerTask);
                overlays.dismiss();
                StandbyController.restoreIfArmed(TimerMonitorService.this, prefs);
                TimerEngine.onScreenOff(state, now);
                prefs.saveState(state, true);
                notifyStatusChanged();
            } else if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                screenInteractive = true;
                StandbyController.restoreIfArmed(TimerMonitorService.this, prefs);
                TimerConfig cfg = prefs.loadConfig();
                TimerEngine.syncDay(state, TimerPrefs.todayKey());
                TimerEngine.onScreenOn(state, cfg, now);
                prefs.saveState(state, true);
                notifyStatusChanged();
            }
        }
    };

    public static void start(Context ctx) {
        Intent i = new Intent(ctx, TimerMonitorService.class);
        sendAction(ctx, i);
    }

    public static void sendAction(Context ctx, Intent intent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (IllegalStateException | SecurityException ignored) {
            // Android 14 background FGS restriction fallback: ignore cleanly without crashing UI.
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new TimerPrefs(this);
        state = prefs.loadState();
        overlays = new OverlayManager(this);
        powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        if (powerManager != null) {
            screenInteractive = powerManager.isInteractive();
        }
        // Recover original system sleep timeouts if TV rebooted while standby was armed.
        StandbyController.restoreIfArmed(this, prefs);
        // Handle day rollover + both standby screen-off and cold power-strip unplug resets.
        TimerEngine.onServiceBootOrStart(state, prefs.loadConfig(),
                System.currentTimeMillis(), TimerPrefs.todayKey());
        prefs.saveState(state, true);

        startAsForeground();

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenReceiver, filter);

        registerThermalListener();
        rescheduleSleepTimer();
        notifyStatusChanged();

        handler.removeCallbacks(tickTask);
        handler.postDelayed(tickTask, TICK_INTERVAL_MS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            String act = intent.getAction();
            TimerConfig cfg = prefs.loadConfig();
            boolean weekend = TimerPrefs.isTodayWeekend();
            if (ACTION_PREVIEW_STAGE1.equals(act)) {
                overlays.showStage1Banner(Math.max(150, state.sessionMin), true);
            } else if (ACTION_PREVIEW_STAGE2.equals(act)) {
                overlays.showStage2Dialog(state, cfg, weekend, makePreviewCallback(true), true, false);
            } else if (ACTION_PREVIEW_NIGHT.equals(act)) {
                overlays.showStage2Dialog(state, cfg, weekend, makePreviewCallback(true), true, true);
            } else if (ACTION_PREVIEW_THERMAL.equals(act)) {
                TimerState preview = prefs.loadState();
                preview.thermalStatus = Math.max(TimerEngine.THERMAL_MODERATE, preview.thermalStatus);
                overlays.showThermalAlert(preview, cfg, weekend, makePreviewCallback(true), true);
            } else if (ACTION_PREVIEW_SLEEP_WARN.equals(act)) {
                overlays.showSleepTimerWarningBanner(1, true);
            } else if (ACTION_SLEEP_TIMER_UPDATED.equals(act)) {
                TimerState fresh = prefs.loadState();
                state.sleepTimerTargetMs = fresh.sleepTimerTargetMs;
                state.sleepTimerWarned1Min = fresh.sleepTimerWarned1Min;
                rescheduleSleepTimer();
                notifyStatusChanged();
            } else if (ACTION_STANDBY_NOW.equals(act)) {
                overlays.dismiss();
                launchStandbyScreen(CoolingScreenActivity.REASON_MANUAL);
            } else if (ACTION_COOLING_DONE.equals(act)) {
                int cooled = intent.getIntExtra(EXTRA_COOLED_MIN, 15);
                TimerEngine.onCoolingCompleted(state, cooled);
                prefs.saveState(state, true);
                notifyStatusChanged();
            } else if (ACTION_STATE_CHANGED.equals(act)) {
                notifyStatusChanged();
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tickTask);
        handler.removeCallbacks(thermalDebounceTask);
        handler.removeCallbacks(sleepTimerTask);
        try {
            unregisterReceiver(screenReceiver);
        } catch (Exception ignored) {
        }
        unregisterThermalListener();
        overlays.dismiss();
        prefs.saveState(state, true);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Timer TV Pemantau Layar", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        Notification.Builder nb = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        Notification n = nb
                .setContentTitle("Timer TV aktif")
                .setContentText("Memantau durasi layar QLED secara offline")
                .setSmallIcon(R.drawable.ic_launcher)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private int readCurrentThermalStatus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
            try {
                return powerManager.getCurrentThermalStatus();
            } catch (Exception ignored) {
            }
        }
        return state.thermalStatus;
    }

    private boolean evaluateThermalAndAlert(int thermalLevel, long nowMs) {
        TimerEngine.PromptDecision d = TimerEngine.onThermalChange(state, thermalLevel, nowMs);
        prefs.saveState(state, false);
        notifyStatusChanged();
        if (d == TimerEngine.PromptDecision.THERMAL_ALERT && screenInteractive) {
            overlays.showThermalAlert(state, prefs.loadConfig(),
                    TimerPrefs.isTodayWeekend(), makeOverlayCallback(), false);
            return true;
        }
        // Schedule a 2-minute follow-up if thermal just crossed >= MODERATE so steady heat still alerts.
        if (thermalLevel >= TimerEngine.THERMAL_MODERATE && screenInteractive) {
            handler.removeCallbacks(thermalDebounceTask);
            handler.postDelayed(thermalDebounceTask, THERMAL_DEBOUNCE_CHECK_MS);
        } else if (thermalLevel < TimerEngine.THERMAL_MODERATE) {
            handler.removeCallbacks(thermalDebounceTask);
        }
        return false;
    }

    private void registerThermalListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
            try {
                evaluateThermalAndAlert(powerManager.getCurrentThermalStatus(), System.currentTimeMillis());
                PowerManager.OnThermalStatusChangedListener l = status -> handler.post(() ->
                        evaluateThermalAndAlert(status, System.currentTimeMillis()));
                powerManager.addThermalStatusListener(l);
                thermalListener = l;
            } catch (Exception ignored) {
            }
        }
    }

    private void unregisterThermalListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null && thermalListener != null) {
            try {
                powerManager.removeThermalStatusListener((PowerManager.OnThermalStatusChangedListener) thermalListener);
            } catch (Exception ignored) {
            }
            thermalListener = null;
        }
    }

    private void onMinuteTick() {
        if (powerManager != null && !powerManager.isInteractive()) {
            screenInteractive = false;
            return;
        }
        screenInteractive = true;

        Calendar nowCal = Calendar.getInstance();
        long nowMs = nowCal.getTimeInMillis();

        // Priority #0: Direct Sleep Timer (immediate standby when countdown finishes, no dialog wait)
        if (checkSleepTimerNow(nowMs)) {
            return;
        }

        // Priority #1: re-evaluate thermal every minute so steady elevated heat re-alerts after 15-min defer.
        int currentThermal = readCurrentThermalStatus();
        boolean thermalTriggered = evaluateThermalAndAlert(currentThermal, nowMs);

        TimerConfig cfg = prefs.loadConfig();
        String dayKey = TimerPrefs.formatDayKey(nowCal);
        int dow = nowCal.get(Calendar.DAY_OF_WEEK);
        boolean isWeekend = (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY);

        String fgPkg = ForegroundAppDetector.getForegroundPackage(this, lastFgQueryMs, cachedFgPkg);
        lastFgQueryMs = nowMs;
        if (fgPkg != null && !fgPkg.isEmpty()) {
            cachedFgPkg = fgPkg;
        }

        // Always suppress Stage 1/2 on our own Dashboard & Cooling Screen, independent of whitelist/UsageStats.
        boolean suppressNonThermal = isOwnUiVisible() || getPackageName().equals(fgPkg);

        TimerEngine.PromptDecision decision = TimerEngine.evaluateTick(
                state, cfg, nowMs, dayKey, isWeekend,
                nowCal.get(Calendar.HOUR_OF_DAY), nowCal.get(Calendar.MINUTE),
                fgPkg, suppressNonThermal);
        prefs.saveState(state, false);
        notifyStatusChanged();

        if (!thermalTriggered) {
            if (decision == TimerEngine.PromptDecision.STAGE1_BANNER) {
                overlays.showStage1Banner(state.sessionMin, false);
            } else if (decision == TimerEngine.PromptDecision.NIGHT_DIALOG) {
                overlays.showStage2Dialog(state, cfg, isWeekend, makeOverlayCallback(), false, true);
            } else if (decision == TimerEngine.PromptDecision.STAGE2_DIALOG) {
                overlays.showStage2Dialog(state, cfg, isWeekend, makeOverlayCallback(), false, false);
            }
        }
    }

    private boolean checkSleepTimerNow(long nowMs) {
        TimerEngine.PromptDecision sleepDec = TimerEngine.evaluateSleepTimer(state, nowMs);
        if (sleepDec == TimerEngine.PromptDecision.SLEEP_TIMER_STANDBY) {
            handler.removeCallbacks(sleepTimerTask);
            prefs.saveState(state, true);
            notifyStatusChanged();
            overlays.dismiss();
            launchStandbyScreen(CoolingScreenActivity.REASON_SLEEP_TIMER);
            return true;
        }
        if (sleepDec == TimerEngine.PromptDecision.SLEEP_TIMER_WARNING) {
            prefs.saveState(state, true);
            overlays.showSleepTimerWarningBanner(1, false);
        }
        rescheduleSleepTimer();
        return false;
    }

    private void rescheduleSleepTimer() {
        handler.removeCallbacks(sleepTimerTask);
        if (!screenInteractive || state.sleepTimerTargetMs <= 0L) return;
        long now = System.currentTimeMillis();
        long rem = state.sleepTimerTargetMs - now;
        if (rem <= 0L) {
            handler.post(sleepTimerTask);
            return;
        }
        long delayMs;
        if (!state.sleepTimerWarned1Min && rem > TimerEngine.SLEEP_TIMER_WARN_WINDOW_MS) {
            delayMs = Math.max(1_000L, rem - 60_000L);
        } else {
            delayMs = Math.max(500L, rem + 250L);
        }
        handler.postDelayed(sleepTimerTask, delayMs);
    }

    private OverlayManager.Callback makePreviewCallback(boolean allowStandbyTest) {
        return new OverlayManager.Callback() {
            @Override public void onRestSelected() {
                if (allowStandbyTest) {
                    launchStandbyScreen(CoolingScreenActivity.REASON_MANUAL);
                }
            }
            @Override public void onSnoozeSelected() {}
            @Override public void onNightSnoozeSelected() {}
            @Override public void onStage2AutoStandby() {
                if (allowStandbyTest) {
                    launchStandbyScreen(CoolingScreenActivity.REASON_AUTO_STANDBY);
                }
            }
            @Override public void onNightAutoStandby() {
                if (allowStandbyTest) {
                    launchStandbyScreen(CoolingScreenActivity.REASON_NIGHT);
                }
            }
            @Override public void onThermalRestSelected() {
                if (allowStandbyTest) {
                    launchStandbyScreen(CoolingScreenActivity.REASON_MANUAL);
                }
            }
            @Override public void onThermalDeferSelected() {}
        };
    }

    private void launchStandbyScreen(String reason) {
        Intent i = new Intent(TimerMonitorService.this, CoolingScreenActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        i.putExtra(CoolingScreenActivity.EXTRA_STANDBY_MODE, true);
        i.putExtra(CoolingScreenActivity.EXTRA_STANDBY_REASON, reason);
        startActivity(i);
    }

    private OverlayManager.Callback makeOverlayCallback() {
        return new OverlayManager.Callback() {
            @Override
            public void onRestSelected() {
                TimerConfig cfg = prefs.loadConfig();
                TimerEngine.onUserRestAck(state, System.currentTimeMillis());
                prefs.saveState(state, true);
                notifyStatusChanged();
                if (cfg.restActionCooling) {
                    Intent i = new Intent(TimerMonitorService.this, CoolingScreenActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } else {
                    // "Matikan TV" now actually puts TV into hardware standby (15s dark countdown with cancel).
                    launchStandbyScreen(CoolingScreenActivity.REASON_MANUAL);
                }
            }

            @Override
            public void onSnoozeSelected() {
                TimerEngine.onUserSnooze(state, prefs.loadConfig(), System.currentTimeMillis());
                prefs.saveState(state, true);
                notifyStatusChanged();
            }

            @Override
            public void onNightSnoozeSelected() {
                TimerEngine.onUserNightSnooze(state, prefs.loadConfig(), System.currentTimeMillis());
                prefs.saveState(state, true);
                notifyStatusChanged();
            }

            @Override
            public void onStage2AutoStandby() {
                TimerEngine.onUserRestAck(state, System.currentTimeMillis());
                prefs.saveState(state, true);
                notifyStatusChanged();
                launchStandbyScreen(CoolingScreenActivity.REASON_AUTO_STANDBY);
            }

            @Override
            public void onNightAutoStandby() {
                TimerEngine.onUserRestAck(state, System.currentTimeMillis());
                prefs.saveState(state, true);
                notifyStatusChanged();
                launchStandbyScreen(CoolingScreenActivity.REASON_NIGHT);
            }

            @Override
            public void onThermalRestSelected() {
                TimerEngine.onThermalDefer(state, System.currentTimeMillis());
                prefs.saveState(state, true);
                notifyStatusChanged();
                launchStandbyScreen(CoolingScreenActivity.REASON_MANUAL);
            }

            @Override
            public void onThermalDeferSelected() {
                TimerEngine.onThermalDefer(state, System.currentTimeMillis());
                prefs.saveState(state, true);
                notifyStatusChanged();
            }
        };
    }

    private void notifyStatusChanged() {
        try {
            getContentResolver().notifyChange(StatusProvider.TURNS_URI, null);
        } catch (Exception ignored) {
        }
        Intent b = new Intent(ACTION_STATE_CHANGED);
        b.setPackage(getPackageName());
        sendBroadcast(b);
    }
}
