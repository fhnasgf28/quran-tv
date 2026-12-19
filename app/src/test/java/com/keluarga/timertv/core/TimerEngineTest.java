package com.keluarga.timertv.core;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class TimerEngineTest {
    private static final long MIN = 60_000L;
    private static final long T0 = 1_765_200_000_000L;

    @Test
    public void stage1FiresOnceAt150MinutesNonstop() {
        TimerConfig cfg = TimerConfig.defaults();
        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 149;
        st.dailyMin = 149;

        TimerEngine.PromptDecision d1 = TimerEngine.evaluateTick(
                st, cfg, T0, "2026-12-09", false, 15, 0, "com.google.android.youtube.tv");
        assertEquals(TimerEngine.PromptDecision.STAGE1_BANNER, d1);
        assertEquals(150, st.sessionMin);
        assertTrue(st.stage1ShownThisSession);

        // Next minute does not re-fire Stage 1
        TimerEngine.PromptDecision d2 = TimerEngine.evaluateTick(
                st, cfg, T0 + MIN, "2026-12-09", false, 15, 1, "com.google.android.youtube.tv");
        assertEquals(TimerEngine.PromptDecision.NONE, d2);
        assertEquals(151, st.sessionMin);
    }

    @Test
    public void stage2FiresAt210MinutesSessionAndSnoozes30Minutes() {
        TimerConfig cfg = TimerConfig.defaults();
        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 209;
        st.dailyMin = 209;
        st.stage1ShownThisSession = true;

        TimerEngine.PromptDecision d1 = TimerEngine.evaluateTick(
                st, cfg, T0, "2026-12-09", false, 16, 0, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.STAGE2_DIALOG, d1);

        // User snoozes +1 hour (new 60-min default)
        TimerEngine.onUserSnooze(st, cfg, T0);
        assertEquals(1, st.snoozeCount);

        // 59 minutes later: still suppressed
        TimerEngine.PromptDecision d2 = TimerEngine.evaluateTick(
                st, cfg, T0 + 59 * MIN, "2026-12-09", false, 16, 59, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.NONE, d2);

        // 60 minutes later: fires again
        TimerEngine.PromptDecision d3 = TimerEngine.evaluateTick(
                st, cfg, T0 + 60 * MIN, "2026-12-09", false, 17, 0, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.STAGE2_DIALOG, d3);
    }

    @Test
    public void standbyUnder15MinPreservesSessionWhile15MinResetsSession() {
        TimerConfig cfg = TimerConfig.defaults();
        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 180;
        st.dailyMin = 180;
        st.stage1ShownThisSession = true;
        st.snoozeCount = 1;

        // Standby 10 minutes: must NOT reset session
        TimerEngine.onScreenOff(st, T0);
        TimerEngine.onScreenOn(st, cfg, T0 + 10 * MIN);
        assertEquals(180, st.sessionMin);
        assertTrue(st.stage1ShownThisSession);
        assertEquals(1, st.snoozeCount);

        // Standby 15 minutes: MUST reset session & record rest duration
        TimerEngine.onScreenOff(st, T0 + 20 * MIN);
        TimerEngine.onScreenOn(st, cfg, T0 + 35 * MIN);
        assertEquals(0, st.sessionMin);
        assertFalse(st.stage1ShownThisSession);
        assertEquals(0, st.snoozeCount);
        assertEquals(15, st.lastRestDurationMin);
        assertEquals(180, st.dailyMin); // Daily total stays intact!
    }

    @Test
    public void midnightRolloverArchivesHistoryAndPreservesSession() {
        TimerConfig cfg = TimerConfig.defaults();
        TimerState st = TimerState.fresh("2026-12-08");
        st.sessionMin = 95;
        st.dailyMin = 310;
        for (int i = 1; i <= 7; i++) {
            st.historyByDay.put("2026-12-0" + i, i * 60);
        }

        TimerEngine.PromptDecision d = TimerEngine.evaluateTick(
                st, cfg, T0, "2026-12-09", false, 10, 1, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.NONE, d);
        assertEquals("2026-12-09", st.dayKey);
        assertEquals(1, st.dailyMin);
        assertEquals(96, st.sessionMin);
        assertEquals(Integer.valueOf(310), st.historyByDay.get("2026-12-08"));
        assertTrue("History capped at 7 archived days", st.historyByDay.size() <= 7);
    }

    @Test
    public void whitelistSuppressesStage1And2WhileCountingTimeButAllowsThermalAlert() {
        TimerConfig cfg = TimerConfig.defaults();
        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 209;
        st.dailyMin = 209;

        // Inside Al-Qur'an TV: counts time, suppresses Stage 2
        TimerEngine.PromptDecision dIn = TimerEngine.evaluateTick(
                st, cfg, T0, "2026-12-09", false, 19, 0, "com.keluarga.qurantv");
        assertEquals(TimerEngine.PromptDecision.NONE, dIn);
        assertEquals(210, st.sessionMin);
        assertEquals(210, st.dailyMin);

        // Emergency thermal alert STILL fires even inside whitelisted app (after 2-min debounce)
        TimerEngine.PromptDecision dTherm0 = TimerEngine.onThermalChange(
                st, TimerEngine.THERMAL_MODERATE, T0 + MIN);
        assertEquals(TimerEngine.PromptDecision.NONE, dTherm0);
        TimerEngine.PromptDecision dTherm2 = TimerEngine.onThermalChange(
                st, TimerEngine.THERMAL_MODERATE, T0 + 3 * MIN);
        assertEquals(TimerEngine.PromptDecision.THERMAL_ALERT, dTherm2);

        // After leaving Al-Qur'an TV: Stage 2 fires cleanly
        TimerEngine.PromptDecision dOut = TimerEngine.evaluateTick(
                st, cfg, T0 + 4 * MIN, "2026-12-09", false, 19, 4, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.STAGE2_DIALOG, dOut);
    }

    @Test
    public void weekendDailyLimitOverridesWeekdayAndZeroDisablesDailyQuota() {
        TimerConfig cfg = TimerConfig.defaults().withDailyLimits(360, 480);
        assertEquals(360, TimerEngine.effectiveDailyLimitMin(cfg, false));
        assertEquals(480, TimerEngine.effectiveDailyLimitMin(cfg, true));

        // On weekend at 370m daily (session only 40m): must NOT trigger Stage 2 yet
        TimerState st = TimerState.fresh("2026-12-12");
        st.sessionMin = 40;
        st.dailyMin = 369;
        TimerEngine.PromptDecision dSat = TimerEngine.evaluateTick(
                st, cfg, T0, "2026-12-12", true, 14, 0, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.NONE, dSat);

        // On weekday at 360m daily: MUST trigger Stage 2
        TimerState stMon = TimerState.fresh("2026-12-14");
        stMon.sessionMin = 40;
        stMon.dailyMin = 359;
        TimerEngine.PromptDecision dMon = TimerEngine.evaluateTick(
                stMon, cfg, T0, "2026-12-14", false, 14, 0, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.STAGE2_DIALOG, dMon);

        // Weekend "Sama" (-1) inherits weekday; weekday "Mati" (0) disables daily limit
        TimerConfig sameCfg = TimerConfig.defaults().withDailyLimits(0, -1);
        assertEquals(0, TimerEngine.effectiveDailyLimitMin(sameCfg, false));
        assertEquals(0, TimerEngine.effectiveDailyLimitMin(sameCfg, true));
    }

    @Test
    public void backwardClockJumpNeverProducesNegativeRestOrInfiniteLoop() {
        TimerConfig cfg = TimerConfig.defaults();
        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 60;
        TimerEngine.onScreenOff(st, T0);
        // Clock jumped backwards by 5 hours
        TimerEngine.onScreenOn(st, cfg, T0 - 300 * MIN);
        assertEquals(60, st.sessionMin);
        assertEquals(0, st.lastRestDurationMin);
    }

    @Test
    public void nightReminderDefaultCovers2330To0400AndRespectsSnooze() {
        TimerConfig cfg = TimerConfig.defaults();
        assertEquals(23, cfg.nightHour);
        assertEquals(30, cfg.nightMin);
        assertEquals(60, cfg.snoozeMin);
        assertEquals(600, cfg.dailyWeekdayMin);
        assertEquals("1 jam", TimerEngine.formatSnoozeLabel(60));
        assertEquals("30 menit", TimerEngine.formatSnoozeLabel(30));

        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 20;
        st.dailyMin = 120;

        // 23:29 -> still daytime
        TimerEngine.PromptDecision before = TimerEngine.evaluateTick(
                st, cfg, T0, "2026-12-09", false, 23, 29, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.NONE, before);

        // 23:30 -> strict Night Mode triggers
        TimerEngine.PromptDecision after = TimerEngine.evaluateTick(
                st, cfg, T0 + MIN, "2026-12-09", false, 23, 30, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.NIGHT_DIALOG, after);

        // User snoozes +60 min: stays quiet for 59 min, re-fires at 60 min (00:30)
        TimerEngine.onUserSnooze(st, cfg, T0 + MIN);
        TimerEngine.PromptDecision snoozed = TimerEngine.evaluateTick(
                st, cfg, T0 + 60 * MIN, "2026-12-10", false, 0, 29, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.NONE, snoozed);

        TimerEngine.PromptDecision reFired = TimerEngine.evaluateTick(
                st, cfg, T0 + 61 * MIN, "2026-12-10", false, 0, 30, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.NIGHT_DIALOG, reFired);

        // 03:59 -> still Night Mode; 04:00 -> back to daytime (NONE)
        st.snoozeUntilMs = 0L;
        assertEquals(TimerEngine.PromptDecision.NIGHT_DIALOG,
                TimerEngine.evaluateTick(st, cfg, T0 + 270 * MIN, "2026-12-10", false, 3, 59, "com.mitv.livetv"));
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.evaluateTick(st, cfg, T0 + 271 * MIN, "2026-12-10", false, 4, 0, "com.mitv.livetv"));
    }

    @Test
    public void minutesUntilNextBreakReflectsNearestThreshold() {
        TimerConfig cfg = TimerConfig.defaults(); // stage1=150, stage2=210, daily=600
        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 80;
        st.dailyMin = 255;
        // 150 - 80 = 70 min to Stage 1
        assertEquals(70, TimerEngine.minutesUntilNextBreak(st, cfg, false));

        st.stage1ShownThisSession = true;
        st.sessionMin = 160;
        // 210 - 160 = 50 min to Stage 2
        assertEquals(50, TimerEngine.minutesUntilNextBreak(st, cfg, false));

        // Daily limit closer (600 - 585 = 15 min)
        st.sessionMin = 30;
        st.stage1ShownThisSession = false;
        st.dailyMin = 585;
        assertEquals(15, TimerEngine.minutesUntilNextBreak(st, cfg, false));
    }

    @Test
    public void thermalRequiresTwoMinuteDebounceAndReAlertsOnSteadyHeatAfterDefer() {
        TimerState st = TimerState.fresh("2026-12-09");

        // Initial spike: must NOT fire immediately (2-min debounce)
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.onThermalChange(st, TimerEngine.THERMAL_MODERATE, T0));
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.onThermalChange(st, TimerEngine.THERMAL_MODERATE, T0 + MIN));

        // Brief cooldown resets debounce window
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.onThermalChange(st, TimerEngine.THERMAL_LIGHT, T0 + 2 * MIN));
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.onThermalChange(st, TimerEngine.THERMAL_MODERATE, T0 + 3 * MIN));
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.onThermalChange(st, TimerEngine.THERMAL_MODERATE, T0 + 4 * MIN));

        // Sustained 2 minutes at MODERATE fires alert
        assertEquals(TimerEngine.PromptDecision.THERMAL_ALERT,
                TimerEngine.onThermalChange(st, TimerEngine.THERMAL_MODERATE, T0 + 5 * MIN));

        // User defers 15 minutes; steady MODERATE must stay quiet for 14m, then re-alert at 15m
        TimerEngine.onThermalDefer(st, T0 + 5 * MIN);
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.onThermalChange(st, TimerEngine.THERMAL_MODERATE, T0 + 19 * MIN));
        assertEquals(TimerEngine.PromptDecision.THERMAL_ALERT,
                TimerEngine.onThermalChange(st, TimerEngine.THERMAL_MODERATE, T0 + 20 * MIN));
    }

    @Test
    public void suppressNonThermalHidesPopupsEvenWhenWhitelistEmpty() {
        TimerConfig cfg = TimerConfig.defaults().withWhitelist(java.util.Collections.emptySet());
        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 209;
        st.dailyMin = 209;

        TimerEngine.PromptDecision d = TimerEngine.evaluateTick(
                st, cfg, T0, "2026-12-09", false, 18, 0, "", true);
        assertEquals(TimerEngine.PromptDecision.NONE, d);
        assertEquals(210, st.sessionMin);
    }

    @Test
    public void syncDayAndRolloverIgnoreBackwardClockJumps() {
        TimerConfig cfg = TimerConfig.defaults();
        TimerState st = TimerState.fresh("2026-12-09");
        st.dailyMin = 240;
        st.sessionMin = 50;

        // Backward RTC jump to 1970 or yesterday must NOT wipe today's minutes or corrupt history
        assertFalse(TimerEngine.syncDay(st, "1970-01-01"));
        assertFalse(TimerEngine.syncDay(st, "2026-12-08"));
        assertEquals("2026-12-09", st.dayKey);
        assertEquals(240, st.dailyMin);
        assertTrue(st.historyByDay.isEmpty());

        TimerEngine.evaluateTick(st, cfg, T0, "2026-12-08", false, 12, 0, "com.mitv.livetv");
        assertEquals("2026-12-09", st.dayKey);
        assertEquals(241, st.dailyMin);

        // Forward day rollover works cleanly
        assertTrue(TimerEngine.syncDay(st, "2026-12-10"));
        assertEquals("2026-12-10", st.dayKey);
        assertEquals(0, st.dailyMin);
        assertEquals(Integer.valueOf(241), st.historyByDay.get("2026-12-09"));
    }

    @Test
    public void backwardClockJumpDoesNotLockOutSnoozeOrThermalDefer() {
        TimerConfig cfg = TimerConfig.defaults();
        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 209;
        st.dailyMin = 209;

        // Clock was mistakenly 1 year in future when snooze was set
        long futureMs = T0 + 365L * 24L * 60L * MIN;
        TimerEngine.onUserSnooze(st, cfg, futureMs);
        TimerEngine.onThermalDefer(st, futureMs);

        // NTP pulls clock back to T0 -> absurd future snooze must be cleared
        TimerEngine.PromptDecision d = TimerEngine.evaluateTick(
                st, cfg, T0, "2026-12-09", false, 15, 0, "com.mitv.livetv");
        assertEquals(TimerEngine.PromptDecision.STAGE2_DIALOG, d);

        TimerEngine.onThermalChange(st, TimerEngine.THERMAL_MODERATE, T0);
        TimerEngine.PromptDecision dt = TimerEngine.onThermalChange(
                st, TimerEngine.THERMAL_MODERATE, T0 + 2 * MIN);
        assertEquals(TimerEngine.PromptDecision.THERMAL_ALERT, dt);
    }

    @Test
    public void coldRebootWithoutScreenOffResetsSessionAfterCooldownGap() {
        TimerConfig cfg = TimerConfig.defaults();
        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 180;
        st.dailyMin = 180;
        st.stage1ShownThisSession = true;
        st.lastActiveAtMs = T0;
        st.screenOffAtMs = 0L; // Unplugged power strip: no ACTION_SCREEN_OFF received

        // Restart 5 min later: keep session
        TimerEngine.onServiceBootOrStart(st, cfg, T0 + 5 * MIN, "2026-12-09");
        assertEquals(180, st.sessionMin);

        // Restart 20 min later: reset session
        TimerEngine.onServiceBootOrStart(st, cfg, T0 + 25 * MIN, "2026-12-09");
        assertEquals(0, st.sessionMin);
        assertFalse(st.stage1ShownThisSession);
        assertEquals(20, st.lastRestDurationMin);
    }

    @Test
    public void minutesUntilNextBreakAccountsForActiveSnoozeWindow() {
        TimerConfig cfg = TimerConfig.defaults();
        TimerState st = TimerState.fresh("2026-12-09");
        st.sessionMin = 215;
        st.dailyMin = 215;
        st.stage1ShownThisSession = true;

        // Without snooze: due immediately (0 min)
        assertEquals(0, TimerEngine.minutesUntilNextBreak(st, cfg, false, T0));

        // After snoozing +60 min (default): next break is 60 min away, not 0
        TimerEngine.onUserSnooze(st, cfg, T0);
        assertEquals(60, TimerEngine.minutesUntilNextBreak(st, cfg, false, T0));
        assertEquals(30, TimerEngine.minutesUntilNextBreak(st, cfg, false, T0 + 30 * MIN));
        assertEquals(0, TimerEngine.minutesUntilNextBreak(st, cfg, false, T0 + 60 * MIN));
    }

    @Test
    public void sleepTimerWarnsAtOneMinuteTriggersStandbyAtZeroAndCancelsOnScreenOff() {
        TimerState st = TimerState.fresh("2026-12-15");
        TimerEngine.startSleepTimerMinutes(st, 45, T0);
        assertEquals(45, TimerEngine.sleepTimerRemainingMinutes(st, T0));
        assertEquals(TimerEngine.PromptDecision.NONE, TimerEngine.evaluateSleepTimer(st, T0 + 40 * MIN));
        assertEquals(5, TimerEngine.sleepTimerRemainingMinutes(st, T0 + 40 * MIN));

        // 1 minute left -> soft warning fires ONCE
        assertEquals(TimerEngine.PromptDecision.SLEEP_TIMER_WARNING,
                TimerEngine.evaluateSleepTimer(st, T0 + 44 * MIN));
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.evaluateSleepTimer(st, T0 + 44 * MIN + 15_000L));

        // Extend +15 min while warning already fired -> resets warning and adds 15 min
        TimerEngine.extendSleepTimerMinutes(st, 15, T0 + 44 * MIN + 20_000L);
        assertEquals(16, TimerEngine.sleepTimerRemainingMinutes(st, T0 + 44 * MIN + 20_000L));
        assertFalse(st.sleepTimerWarned1Min);

        // Reach 0 -> triggers direct SLEEP_TIMER_STANDBY and clears timer
        assertEquals(TimerEngine.PromptDecision.SLEEP_TIMER_STANDBY,
                TimerEngine.evaluateSleepTimer(st, st.sleepTimerTargetMs));
        assertEquals(0L, st.sleepTimerTargetMs);

        // Manual screen off cancels active Sleep Timer safely
        TimerEngine.startSleepTimerMinutes(st, 30, T0);
        TimerEngine.onScreenOff(st, T0 + 5 * MIN);
        assertEquals(0L, st.sleepTimerTargetMs);
        assertEquals(TimerEngine.PromptDecision.NONE, TimerEngine.evaluateSleepTimer(st, T0 + 35 * MIN));
    }

    @Test
    public void targetClockMinutesAndCustomNightWindowWithSeparateNightSnooze() {
        assertEquals(90, TimerEngine.minutesUntilTargetClock(21, 30, 23, 0));
        assertEquals(150, TimerEngine.minutesUntilTargetClock(22, 0, 0, 30));
        assertEquals(24 * 60, TimerEngine.minutesUntilTargetClock(23, 0, 23, 0));

        // Custom night window 22:45 - 04:30 with dedicated 20-min night snooze (daytime remains 60m)
        TimerConfig cfg = TimerConfig.defaults().withNightWindow(22, 45, 4, 30, 20);
        assertEquals(60, cfg.snoozeMin);
        assertEquals(20, cfg.effectiveNightSnoozeMin());

        TimerState st = TimerState.fresh("2026-12-15");
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.evaluateTick(st, cfg, T0, "2026-12-15", false, 22, 44, "com.mitv.livetv"));
        assertEquals(TimerEngine.PromptDecision.NIGHT_DIALOG,
                TimerEngine.evaluateTick(st, cfg, T0 + MIN, "2026-12-15", false, 22, 45, "com.mitv.livetv"));

        TimerEngine.onUserNightSnooze(st, cfg, T0 + MIN);
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.evaluateTick(st, cfg, T0 + 20 * MIN, "2026-12-15", false, 23, 4, "com.mitv.livetv"));
        assertEquals(TimerEngine.PromptDecision.NIGHT_DIALOG,
                TimerEngine.evaluateTick(st, cfg, T0 + 21 * MIN, "2026-12-15", false, 23, 5, "com.mitv.livetv"));

        st.snoozeUntilMs = 0L;
        assertEquals(TimerEngine.PromptDecision.NIGHT_DIALOG,
                TimerEngine.evaluateTick(st, cfg, T0 + 300 * MIN, "2026-12-16", false, 4, 29, "com.mitv.livetv"));
        assertEquals(TimerEngine.PromptDecision.NONE,
                TimerEngine.evaluateTick(st, cfg, T0 + 301 * MIN, "2026-12-16", false, 4, 30, "com.mitv.livetv"));
    }

    @Test
    public void daytimeStage2AutoStandbyDefaultsTo5MinAndSupportsCustomOrOff() {
        TimerConfig def = TimerConfig.defaults();
        assertEquals(5, def.stage2AutoStandbyMin);
        assertEquals(300, TimerEngine.autoStandbySecondsForDialog(def, false));
        assertEquals(120, TimerEngine.autoStandbySecondsForDialog(def, true));

        TimerConfig custom = def.withStage2AutoStandby(3);
        assertEquals(180, TimerEngine.autoStandbySecondsForDialog(custom, false));
        assertEquals(120, TimerEngine.autoStandbySecondsForDialog(custom, true));

        TimerConfig off = def.withStage2AutoStandby(0);
        assertEquals(0, TimerEngine.autoStandbySecondsForDialog(off, false));
        assertEquals(120, TimerEngine.autoStandbySecondsForDialog(off, true));
    }
}
