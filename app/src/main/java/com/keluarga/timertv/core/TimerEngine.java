package com.keluarga.timertv.core;

/**
 * Pure JVM deterministic state machine for Timer TV.
 */
public final class TimerEngine {
    public static final int THERMAL_NONE = 0;
    public static final int THERMAL_LIGHT = 1;
    public static final int THERMAL_MODERATE = 2;
    public static final int THERMAL_SEVERE = 3;
    public static final int THERMAL_CRITICAL = 4;

    public static final long REST_ACK_RECHECK_MS = 15L * 60_000L;
    public static final long THERMAL_DEFER_MS = 15L * 60_000L;
    public static final long THERMAL_DEBOUNCE_MS = 2L * 60_000L;
    public static final long NIGHT_AUTO_STANDBY_MS = 2L * 60_000L;
    public static final int DEFAULT_STAGE2_AUTO_STANDBY_MIN = 5;
    public static final long SLEEP_TIMER_MAX_MS = 12L * 60L * 60_000L;
    public static final long SLEEP_TIMER_WARN_WINDOW_MS = 65_000L;
    private static final long CLOCK_SLACK_MS = 60_000L;

    public enum PromptDecision {
        NONE,
        STAGE1_BANNER,
        STAGE2_DIALOG,
        NIGHT_DIALOG,
        THERMAL_ALERT,
        SLEEP_TIMER_WARNING,
        SLEEP_TIMER_STANDBY
    }

    private TimerEngine() {}

    public static int autoStandbySecondsForDialog(TimerConfig cfg, boolean isNightMode) {
        if (isNightMode) {
            return (int) (NIGHT_AUTO_STANDBY_MS / 1000L);
        }
        return (cfg != null && cfg.stage2AutoStandbyMin > 0) ? (cfg.stage2AutoStandbyMin * 60) : 0;
    }

    public static int effectiveDailyLimitMin(TimerConfig cfg, boolean isWeekend) {
        if (isWeekend && cfg.dailyWeekendMin >= 0) {
            return cfg.dailyWeekendMin;
        }
        return Math.max(0, cfg.dailyWeekdayMin);
    }

    /**
     * Rolls over daily total only when currentDayKey is strictly after state.dayKey,
     * protecting 7-day history against backward RTC / NTP clock jumps.
     */
    public static boolean syncDay(TimerState state, String currentDayKey) {
        if (!isValidDayKey(currentDayKey)) return false;
        if (!isValidDayKey(state.dayKey)) {
            state.dayKey = currentDayKey;
            return true;
        }
        if (currentDayKey.compareTo(state.dayKey) > 0) {
            state.archiveDay(state.dayKey, state.dailyMin);
            state.dayKey = currentDayKey;
            state.dailyMin = 0;
            return true;
        }
        return false;
    }

    private static boolean isValidDayKey(String key) {
        if (key == null || key.length() != 10) return false;
        if (key.charAt(4) != '-' || key.charAt(7) != '-') return false;
        for (int i = 0; i < 10; i++) {
            if (i == 4 || i == 7) continue;
            char c = key.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    public static void onScreenOff(TimerState state, long nowMs) {
        state.screenOffAtMs = nowMs;
        state.lastActiveAtMs = nowMs;
        // TV is already off: cancel any pending Sleep Timer so next wake never ambushes user.
        cancelSleepTimer(state);
    }

    public static void onScreenOn(TimerState state, TimerConfig cfg, long nowMs) {
        if (state.screenOffAtMs <= 0L) {
            state.lastActiveAtMs = nowMs;
            return;
        }
        long deltaMs = nowMs - state.screenOffAtMs;
        state.screenOffAtMs = 0L;
        state.lastActiveAtMs = nowMs;
        if (deltaMs < 0L) {
            // Backward clock jump: preserve current session safely.
            return;
        }
        int offMin = (int) (deltaMs / 60_000L);
        if (offMin >= cfg.cooldownResetMin) {
            resetSession(state, offMin);
        }
    }

    /**
     * Called when TimerMonitorService starts (including cold boot / power-strip unplug
     * where ACTION_SCREEN_OFF never fired).
     */
    public static void onServiceBootOrStart(TimerState state, TimerConfig cfg, long nowMs, String currentDayKey) {
        syncDay(state, currentDayKey);
        // Never fire an expired sleep timer after cold reboot / power cut.
        if (state.sleepTimerTargetMs > 0L
                && (nowMs >= state.sleepTimerTargetMs
                || state.sleepTimerTargetMs > nowMs + SLEEP_TIMER_MAX_MS + CLOCK_SLACK_MS)) {
            cancelSleepTimer(state);
        }
        if (state.screenOffAtMs > 0L) {
            onScreenOn(state, cfg, nowMs);
            return;
        }
        if (state.lastActiveAtMs > 0L) {
            long gapMs = nowMs - state.lastActiveAtMs;
            if (gapMs >= cfg.cooldownResetMin * 60_000L) {
                resetSession(state, (int) (gapMs / 60_000L));
            }
        }
        state.lastActiveAtMs = nowMs;
    }

    public static void startSleepTimerMinutes(TimerState state, int minutes, long nowMs) {
        int clamped = Math.max(1, Math.min(720, minutes));
        state.sleepTimerTargetMs = nowMs + clamped * 60_000L;
        state.sleepTimerWarned1Min = (clamped < 2);
    }

    public static void extendSleepTimerMinutes(TimerState state, int addMinutes, long nowMs) {
        int add = Math.max(1, addMinutes);
        long base = Math.max(nowMs, state.sleepTimerTargetMs);
        long target = base + add * 60_000L;
        long maxTarget = nowMs + SLEEP_TIMER_MAX_MS;
        state.sleepTimerTargetMs = Math.min(target, maxTarget);
        if (state.sleepTimerTargetMs - nowMs > SLEEP_TIMER_WARN_WINDOW_MS + 15_000L) {
            state.sleepTimerWarned1Min = false;
        }
    }

    public static void cancelSleepTimer(TimerState state) {
        state.sleepTimerTargetMs = 0L;
        state.sleepTimerWarned1Min = false;
    }

    public static long sleepTimerRemainingMs(TimerState state, long nowMs) {
        if (state.sleepTimerTargetMs <= 0L) return 0L;
        long rem = state.sleepTimerTargetMs - nowMs;
        if (rem <= 0L || rem > SLEEP_TIMER_MAX_MS + CLOCK_SLACK_MS) return 0L;
        return rem;
    }

    public static int sleepTimerRemainingMinutes(TimerState state, long nowMs) {
        long rem = sleepTimerRemainingMs(state, nowMs);
        if (rem <= 0L) return 0;
        return (int) ((rem + 59_999L) / 60_000L);
    }

    /** Computes exact minutes from nowHour:nowMin until the next occurrence of targetHour:targetMin (1..1440). */
    public static int minutesUntilTargetClock(int nowHour, int nowMin, int targetHour, int targetMin) {
        int nowTotal = Math.max(0, Math.min(23, nowHour)) * 60 + Math.max(0, Math.min(59, nowMin));
        int targetTotal = Math.max(0, Math.min(23, targetHour)) * 60 + Math.max(0, Math.min(59, targetMin));
        int diff = targetTotal - nowTotal;
        if (diff <= 0) {
            diff += 24 * 60;
        }
        return diff;
    }

    /** Evaluates active one-shot Sleep Timer (fires 1-min soft warning, then direct standby at 0). */
    public static PromptDecision evaluateSleepTimer(TimerState state, long nowMs) {
        if (state.sleepTimerTargetMs <= 0L) return PromptDecision.NONE;
        long rem = state.sleepTimerTargetMs - nowMs;
        if (rem > SLEEP_TIMER_MAX_MS + CLOCK_SLACK_MS) {
            cancelSleepTimer(state);
            return PromptDecision.NONE;
        }
        if (rem <= 0L) {
            cancelSleepTimer(state);
            return PromptDecision.SLEEP_TIMER_STANDBY;
        }
        if (rem <= SLEEP_TIMER_WARN_WINDOW_MS && !state.sleepTimerWarned1Min) {
            state.sleepTimerWarned1Min = true;
            return PromptDecision.SLEEP_TIMER_WARNING;
        }
        return PromptDecision.NONE;
    }

    private static void resetSession(TimerState state, int restMinutes) {
        state.sessionMin = 0;
        state.stage1ShownThisSession = false;
        state.snoozeCount = 0;
        state.snoozeUntilMs = 0L;
        state.lastRestDurationMin = Math.max(1, restMinutes);
    }

    /**
     * Evaluates thermal status with a 2-minute sustained debounce and safe 15-min defer re-alert.
     */
    public static PromptDecision onThermalChange(TimerState state, int thermalLevel, long nowMs) {
        state.thermalStatus = Math.max(THERMAL_NONE, thermalLevel);
        if (state.thermalStatus < THERMAL_MODERATE) {
            state.thermalElevatedSinceMs = 0L;
            return PromptDecision.NONE;
        }
        // Track start of sustained >= MODERATE window; guard against backward clock jump.
        if (state.thermalElevatedSinceMs <= 0L || nowMs < state.thermalElevatedSinceMs) {
            state.thermalElevatedSinceMs = nowMs;
        }
        // Guard thermalSnoozeUntilMs against backward NTP jump from a wrong future clock.
        if (state.thermalSnoozeUntilMs > nowMs + THERMAL_DEFER_MS + CLOCK_SLACK_MS) {
            state.thermalSnoozeUntilMs = 0L;
        }
        if (nowMs - state.thermalElevatedSinceMs < THERMAL_DEBOUNCE_MS) {
            return PromptDecision.NONE;
        }
        if (nowMs >= state.thermalSnoozeUntilMs) {
            return PromptDecision.THERMAL_ALERT;
        }
        return PromptDecision.NONE;
    }

    public static void onThermalDefer(TimerState state, long nowMs) {
        state.thermalSnoozeUntilMs = nowMs + THERMAL_DEFER_MS;
    }

    public static void onUserSnooze(TimerState state, TimerConfig cfg, long nowMs) {
        state.snoozeCount++;
        state.snoozeUntilMs = nowMs + cfg.snoozeMin * 60_000L;
    }

    public static void onUserNightSnooze(TimerState state, TimerConfig cfg, long nowMs) {
        state.snoozeCount++;
        state.snoozeUntilMs = nowMs + cfg.effectiveNightSnoozeMin() * 60_000L;
    }

    public static void onUserRestAck(TimerState state, long nowMs) {
        // User acknowledged rest (or started Cooling Screen); defer Stage 2 re-check by 15 min.
        state.snoozeUntilMs = nowMs + REST_ACK_RECHECK_MS;
    }

    public static void onCoolingCompleted(TimerState state, int cooledMinutes) {
        resetSession(state, cooledMinutes);
    }

    public static PromptDecision evaluateTick(
            TimerState state,
            TimerConfig cfg,
            long nowMs,
            String currentDayKey,
            boolean isWeekend,
            int localHour,
            int localMin,
            String foregroundPkg) {
        return evaluateTick(state, cfg, nowMs, currentDayKey, isWeekend,
                localHour, localMin, foregroundPkg, false);
    }

    /**
     * Advances screen-on tracking by 1 minute and returns which non-thermal reminder (if any) should fire.
     */
    public static PromptDecision evaluateTick(
            TimerState state,
            TimerConfig cfg,
            long nowMs,
            String currentDayKey,
            boolean isWeekend,
            int localHour,
            int localMin,
            String foregroundPkg,
            boolean suppressNonThermal) {
        // Forward-only day rollover at midnight: archive yesterday, reset daily total, keep continuous session.
        syncDay(state, currentDayKey);

        state.sessionMin++;
        state.dailyMin++;
        state.lastActiveAtMs = nowMs;

        // Guard snoozeUntilMs against backward NTP jump from a wrong future clock.
        long maxSnoozeMs = Math.max(
                Math.max(cfg.snoozeMin, cfg.effectiveNightSnoozeMin()) * 60_000L,
                REST_ACK_RECHECK_MS) + CLOCK_SLACK_MS;
        if (state.snoozeUntilMs > nowMs + maxSnoozeMs) {
            state.snoozeUntilMs = 0L;
        }

        // Own UI or whitelisted app (e.g. Al-Qur'an TV): track usage accurately, suppress Stage 1/2.
        if (suppressNonThermal || cfg.isWhitelisted(foregroundPkg)) {
            return PromptDecision.NONE;
        }

        // Check Night Mode first (triggers 2-min auto-standby popup), then daytime Stage 2.
        int dailyLimit = effectiveDailyLimitMin(cfg, isWeekend);
        boolean sessionDue = cfg.stage2Min > 0 && state.sessionMin >= cfg.stage2Min;
        boolean dailyDue = dailyLimit > 0 && state.dailyMin >= dailyLimit;
        boolean nightDue = isNightTimeDue(cfg, localHour, localMin);

        if (nightDue) {
            if (nowMs >= state.snoozeUntilMs) {
                return PromptDecision.NIGHT_DIALOG;
            }
            return PromptDecision.NONE;
        }

        if (sessionDue || dailyDue) {
            if (nowMs >= state.snoozeUntilMs) {
                return PromptDecision.STAGE2_DIALOG;
            }
            return PromptDecision.NONE;
        }

        // Check Stage 1 gentle banner (once per continuous session).
        if (cfg.stage1Min > 0
                && !state.stage1ShownThisSession
                && state.sessionMin >= cfg.stage1Min) {
            state.stage1ShownThisSession = true;
            return PromptDecision.STAGE1_BANNER;
        }

        return PromptDecision.NONE;
    }

    private static boolean isNightTimeDue(TimerConfig cfg, int hour, int min) {
        if (cfg.nightHour < 0) return false;
        int nowTotal = hour * 60 + min;
        int startTotal = cfg.nightHour * 60 + cfg.nightMin;
        int endTotal = cfg.nightEndHour * 60 + cfg.nightEndMin;
        if (startTotal == endTotal) return false;
        if (startTotal > endTotal) {
            // Overnight window e.g. [23:30 .. 23:59] and [00:00 .. 04:00)
            return nowTotal >= startTotal || nowTotal < endTotal;
        }
        // Same-day window e.g. [00:30 .. 04:30)
        return nowTotal >= startTotal && nowTotal < endTotal;
    }

    public static int minutesUntilNextBreak(TimerState state, TimerConfig cfg, boolean isWeekend) {
        return minutesUntilNextBreak(state, cfg, isWeekend, 0L);
    }

    public static int minutesUntilNextBreak(TimerState state, TimerConfig cfg, boolean isWeekend, long nowMs) {
        int best = Integer.MAX_VALUE;
        if (cfg.stage1Min > 0 && !state.stage1ShownThisSession) {
            best = Math.min(best, Math.max(0, cfg.stage1Min - state.sessionMin));
        }
        if (cfg.stage2Min > 0) {
            best = Math.min(best, Math.max(0, cfg.stage2Min - state.sessionMin));
        }
        int dailyLimit = effectiveDailyLimitMin(cfg, isWeekend);
        if (dailyLimit > 0) {
            best = Math.min(best, Math.max(0, dailyLimit - state.dailyMin));
        }
        if (best == Integer.MAX_VALUE) return 0;

        if (best == 0 && nowMs > 0L && state.snoozeUntilMs > nowMs) {
            long remMs = state.snoozeUntilMs - nowMs;
            long maxSnoozeMs = Math.max(
                    Math.max(cfg.snoozeMin, cfg.effectiveNightSnoozeMin()) * 60_000L,
                    REST_ACK_RECHECK_MS) + CLOCK_SLACK_MS;
            if (remMs <= maxSnoozeMs) {
                return (int) ((remMs + 59_999L) / 60_000L);
            }
        }
        return best;
    }

    public static String thermalLabelId(int thermalLevel) {
        if (thermalLevel >= THERMAL_SEVERE) return "Sangat Panas";
        if (thermalLevel >= THERMAL_MODERATE) return "Panas";
        if (thermalLevel == THERMAL_LIGHT) return "Hangat";
        return "Normal";
    }

    public static String thermalCode(int thermalLevel) {
        switch (thermalLevel) {
            case THERMAL_LIGHT: return "LIGHT";
            case THERMAL_MODERATE: return "MODERATE";
            case THERMAL_SEVERE: return "SEVERE";
            case THERMAL_CRITICAL: return "CRITICAL";
            default: return "NONE";
        }
    }

    public static String formatHm(int totalMinutes) {
        int m = Math.max(0, totalMinutes);
        int h = m / 60;
        int rem = m % 60;
        return String.format(java.util.Locale.US, "%02d:%02d", h, rem);
    }

    public static String formatHumanDuration(int totalMinutes) {
        int m = Math.max(0, totalMinutes);
        int h = m / 60;
        int rem = m % 60;
        if (h == 0) return rem + " mnt";
        if (rem == 0) return h + " jam";
        return h + "j " + rem + "m";
    }

    public static String formatSnoozeLabel(int snoozeMinutes) {
        int m = Math.max(1, snoozeMinutes);
        if (m >= 60 && m % 60 == 0) {
            return (m / 60) + " jam";
        }
        if (m > 60) {
            return (m / 60) + "j " + (m % 60) + "m";
        }
        return m + " menit";
    }
}
