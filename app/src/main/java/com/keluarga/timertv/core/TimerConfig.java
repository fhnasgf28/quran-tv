package com.keluarga.timertv.core;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Immutable user configuration for Timer TV.
 */
public final class TimerConfig {
    public static final String DEFAULT_WHITELIST_QURAN = "com.keluarga.qurantv";

    public final int stage1Min;          // 0 = disabled, default 150 (2.5h)
    public final int stage2Min;          // default 210 (3.5h)
    public final int dailyWeekdayMin;    // 0 = disabled, default 480 (8h)
    public final int dailyWeekendMin;    // -1 = same as weekday, 0 = disabled, >0 = weekend limit
    public final int snoozeMin;          // default 30
    public final int cooldownResetMin;   // default 15
    public final boolean restActionCooling; // false = Standby TV (default), true = Layar Gelap
    public final int nightHour;          // -1 = disabled, e.g. 22 or 23
    public final int nightMin;           // e.g. 30 or 0
    public final int nightEndHour;       // default 4 (04:00)
    public final int nightEndMin;        // default 0
    public final int nightSnoozeMin;     // 0 = same as snoozeMin, >0 = dedicated night snooze
    public final int stage2AutoStandbyMin; // 0 = off, default 5 (5-min auto-standby on no response)
    public final Set<String> whitelistedPackages;

    public TimerConfig(
            int stage1Min,
            int stage2Min,
            int dailyWeekdayMin,
            int dailyWeekendMin,
            int snoozeMin,
            int cooldownResetMin,
            boolean restActionCooling,
            int nightHour,
            int nightMin,
            Set<String> whitelistedPackages) {
        this(stage1Min, stage2Min, dailyWeekdayMin, dailyWeekendMin, snoozeMin, cooldownResetMin,
                restActionCooling, nightHour, nightMin, 4, 0, 0, 5, whitelistedPackages);
    }

    public TimerConfig(
            int stage1Min,
            int stage2Min,
            int dailyWeekdayMin,
            int dailyWeekendMin,
            int snoozeMin,
            int cooldownResetMin,
            boolean restActionCooling,
            int nightHour,
            int nightMin,
            int nightEndHour,
            int nightEndMin,
            int nightSnoozeMin,
            Set<String> whitelistedPackages) {
        this(stage1Min, stage2Min, dailyWeekdayMin, dailyWeekendMin, snoozeMin, cooldownResetMin,
                restActionCooling, nightHour, nightMin, nightEndHour, nightEndMin, nightSnoozeMin,
                5, whitelistedPackages);
    }

    public TimerConfig(
            int stage1Min,
            int stage2Min,
            int dailyWeekdayMin,
            int dailyWeekendMin,
            int snoozeMin,
            int cooldownResetMin,
            boolean restActionCooling,
            int nightHour,
            int nightMin,
            int nightEndHour,
            int nightEndMin,
            int nightSnoozeMin,
            int stage2AutoStandbyMin,
            Set<String> whitelistedPackages) {
        this.stage1Min = Math.max(0, stage1Min);
        this.stage2Min = Math.max(0, stage2Min);
        this.dailyWeekdayMin = Math.max(0, dailyWeekdayMin);
        this.dailyWeekendMin = dailyWeekendMin;
        this.snoozeMin = Math.max(1, snoozeMin);
        this.cooldownResetMin = Math.max(1, cooldownResetMin);
        this.restActionCooling = restActionCooling;
        this.nightHour = nightHour;
        this.nightMin = Math.max(0, Math.min(59, nightMin));
        this.nightEndHour = Math.max(0, Math.min(23, nightEndHour));
        this.nightEndMin = Math.max(0, Math.min(59, nightEndMin));
        this.nightSnoozeMin = Math.max(0, nightSnoozeMin);
        this.stage2AutoStandbyMin = Math.max(0, Math.min(60, stage2AutoStandbyMin));
        Set<String> copy = new HashSet<>();
        if (whitelistedPackages != null) {
            copy.addAll(whitelistedPackages);
        }
        this.whitelistedPackages = Collections.unmodifiableSet(copy);
    }

    public static TimerConfig defaults() {
        Set<String> wl = new HashSet<>();
        wl.add(DEFAULT_WHITELIST_QURAN);
        // 2.5h gentle banner, 3.5h polite dialog (5m auto-standby), 10h daily, 1h snooze, strict Night 23:30-04:00 (2m)
        return new TimerConfig(150, 210, 600, -1, 60, 15, false, 23, 30, 4, 0, 0, 5, wl);
    }

    public int effectiveNightSnoozeMin() {
        return nightSnoozeMin > 0 ? nightSnoozeMin : snoozeMin;
    }

    public TimerConfig withStage1(int min) {
        return new TimerConfig(min, stage2Min, dailyWeekdayMin, dailyWeekendMin,
                snoozeMin, cooldownResetMin, restActionCooling, nightHour, nightMin,
                nightEndHour, nightEndMin, nightSnoozeMin, stage2AutoStandbyMin, whitelistedPackages);
    }

    public TimerConfig withStage2(int min) {
        return new TimerConfig(stage1Min, min, dailyWeekdayMin, dailyWeekendMin,
                snoozeMin, cooldownResetMin, restActionCooling, nightHour, nightMin,
                nightEndHour, nightEndMin, nightSnoozeMin, stage2AutoStandbyMin, whitelistedPackages);
    }

    public TimerConfig withStage2AutoStandby(int min) {
        return new TimerConfig(stage1Min, stage2Min, dailyWeekdayMin, dailyWeekendMin,
                snoozeMin, cooldownResetMin, restActionCooling, nightHour, nightMin,
                nightEndHour, nightEndMin, nightSnoozeMin, min, whitelistedPackages);
    }

    public TimerConfig withDailyLimits(int weekdayMin, int weekendMin) {
        return new TimerConfig(stage1Min, stage2Min, weekdayMin, weekendMin,
                snoozeMin, cooldownResetMin, restActionCooling, nightHour, nightMin,
                nightEndHour, nightEndMin, nightSnoozeMin, stage2AutoStandbyMin, whitelistedPackages);
    }

    public TimerConfig withSnooze(int min) {
        return new TimerConfig(stage1Min, stage2Min, dailyWeekdayMin, dailyWeekendMin,
                min, cooldownResetMin, restActionCooling, nightHour, nightMin,
                nightEndHour, nightEndMin, nightSnoozeMin, stage2AutoStandbyMin, whitelistedPackages);
    }

    public TimerConfig withRestActionCooling(boolean cooling) {
        return new TimerConfig(stage1Min, stage2Min, dailyWeekdayMin, dailyWeekendMin,
                snoozeMin, cooldownResetMin, cooling, nightHour, nightMin,
                nightEndHour, nightEndMin, nightSnoozeMin, stage2AutoStandbyMin, whitelistedPackages);
    }

    public TimerConfig withNightReminder(int hour, int min) {
        return new TimerConfig(stage1Min, stage2Min, dailyWeekdayMin, dailyWeekendMin,
                snoozeMin, cooldownResetMin, restActionCooling, hour, min,
                nightEndHour, nightEndMin, nightSnoozeMin, stage2AutoStandbyMin, whitelistedPackages);
    }

    public TimerConfig withNightWindow(int startHour, int startMin, int endHour, int endMin, int nightSnooze) {
        return new TimerConfig(stage1Min, stage2Min, dailyWeekdayMin, dailyWeekendMin,
                snoozeMin, cooldownResetMin, restActionCooling, startHour, startMin,
                endHour, endMin, nightSnooze, stage2AutoStandbyMin, whitelistedPackages);
    }

    public TimerConfig withWhitelist(Set<String> pkgs) {
        return new TimerConfig(stage1Min, stage2Min, dailyWeekdayMin, dailyWeekendMin,
                snoozeMin, cooldownResetMin, restActionCooling, nightHour, nightMin,
                nightEndHour, nightEndMin, nightSnoozeMin, stage2AutoStandbyMin, pkgs);
    }

    public boolean isWhitelisted(String pkg) {
        return pkg != null && !pkg.isEmpty() && whitelistedPackages.contains(pkg);
    }
}
