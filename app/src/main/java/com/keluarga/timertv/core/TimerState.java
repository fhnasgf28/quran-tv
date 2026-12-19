package com.keluarga.timertv.core;

import java.util.TreeMap;

/**
 * Mutable runtime monitoring state persisted across ticks and reboots.
 */
public final class TimerState {
    public String dayKey;
    public int sessionMin;
    public int dailyMin;
    public int lastRestDurationMin;
    public boolean stage1ShownThisSession;
    public int snoozeCount;
    public long snoozeUntilMs;
    public long screenOffAtMs;
    public long lastActiveAtMs;
    public int thermalStatus;
    public long thermalElevatedSinceMs;
    public long thermalSnoozeUntilMs;
    /** Active one-shot Sleep Timer target epoch ms (0 = inactive). */
    public long sleepTimerTargetMs;
    /** Whether the 1-minute gentle corner warning already fired for current Sleep Timer. */
    public boolean sleepTimerWarned1Min;
    /** Archived completed days sorted ascending by ISO date YYYY-MM-DD (max 7 entries). */
    public final TreeMap<String, Integer> historyByDay = new TreeMap<>();

    public static TimerState fresh(String dayKey) {
        TimerState s = new TimerState();
        s.dayKey = dayKey;
        return s;
    }

    public void archiveDay(String finishedDayKey, int minutes) {
        if (finishedDayKey == null || finishedDayKey.isEmpty()) return;
        historyByDay.put(finishedDayKey, Math.max(0, minutes));
        while (historyByDay.size() > 7) {
            historyByDay.pollFirstEntry();
        }
    }
}
