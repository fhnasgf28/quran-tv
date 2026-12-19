package com.keluarga.timertv;

import android.content.Context;
import android.content.SharedPreferences;

import com.keluarga.timertv.core.TimerConfig;
import com.keluarga.timertv.core.TimerState;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Synchronous SharedPreferences persistence for TimerConfig and TimerState.
 */
public final class TimerPrefs {
    private static final String PREF_NAME = "timer_tv_prefs";

    private static final String K_STAGE1 = "cfg_stage1_min";
    private static final String K_STAGE2 = "cfg_stage2_min";
    private static final String K_DAILY_WEEKDAY = "cfg_daily_weekday_min";
    private static final String K_DAILY_WEEKEND = "cfg_daily_weekend_min";
    private static final String K_SNOOZE = "cfg_snooze_min";
    private static final String K_COOLDOWN = "cfg_cooldown_reset_min";
    private static final String K_REST_COOLING = "cfg_rest_cooling";
    private static final String K_NIGHT_H = "cfg_night_hour";
    private static final String K_NIGHT_M = "cfg_night_min";
    private static final String K_NIGHT_END_H = "cfg_night_end_hour";
    private static final String K_NIGHT_END_M = "cfg_night_end_min";
    private static final String K_NIGHT_SNOOZE = "cfg_night_snooze_min";
    private static final String K_STAGE2_AUTO_STANDBY = "cfg_stage2_auto_standby_min";
    private static final String K_WHITELIST = "cfg_whitelist";
    private static final String K_MIGRATED_V12 = "cfg_migrated_v12";

    private static final String S_DAY_KEY = "st_day_key";
    private static final String S_SESSION_MIN = "st_session_min";
    private static final String S_DAILY_MIN = "st_daily_min";
    private static final String S_LAST_REST = "st_last_rest_min";
    private static final String S_STAGE1_SHOWN = "st_stage1_shown";
    private static final String S_SNOOZE_COUNT = "st_snooze_count";
    private static final String S_SNOOZE_UNTIL = "st_snooze_until";
    private static final String S_SCREEN_OFF_AT = "st_screen_off_at";
    private static final String S_LAST_ACTIVE_AT = "st_last_active_at";
    private static final String S_THERMAL = "st_thermal";
    private static final String S_THERMAL_SNOOZE = "st_thermal_snooze";
    private static final String S_SLEEP_TARGET = "st_sleep_target_ms";
    private static final String S_SLEEP_WARNED = "st_sleep_warned";
    private static final String S_HISTORY = "st_history_json";

    private static final String SB_ARMED = "sb_fast_standby_armed";
    private static final String SB_ORIG_SCREEN_OFF = "sb_orig_screen_off_ms";
    private static final String SB_ORIG_SLEEP = "sb_orig_sleep_ms";

    private final SharedPreferences sp;

    public TimerPrefs(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public TimerConfig loadConfig() {
        migrateV12DefaultsIfNeeded();
        TimerConfig def = TimerConfig.defaults();
        Set<String> wl = sp.getStringSet(K_WHITELIST, null);
        Set<String> wlCopy = new HashSet<>();
        if (wl == null) {
            wlCopy.addAll(def.whitelistedPackages);
        } else {
            wlCopy.addAll(wl);
        }
        return new TimerConfig(
                sp.getInt(K_STAGE1, def.stage1Min),
                sp.getInt(K_STAGE2, def.stage2Min),
                sp.getInt(K_DAILY_WEEKDAY, def.dailyWeekdayMin),
                sp.getInt(K_DAILY_WEEKEND, def.dailyWeekendMin),
                sp.getInt(K_SNOOZE, def.snoozeMin),
                sp.getInt(K_COOLDOWN, def.cooldownResetMin),
                sp.getBoolean(K_REST_COOLING, def.restActionCooling),
                sp.getInt(K_NIGHT_H, def.nightHour),
                sp.getInt(K_NIGHT_M, def.nightMin),
                sp.getInt(K_NIGHT_END_H, def.nightEndHour),
                sp.getInt(K_NIGHT_END_M, def.nightEndMin),
                sp.getInt(K_NIGHT_SNOOZE, def.nightSnoozeMin),
                sp.getInt(K_STAGE2_AUTO_STANDBY, def.stage2AutoStandbyMin),
                wlCopy
        );
    }

    /**
     * One-time upgrade from v1.0/v1.1 factory defaults (8h daily, 30m snooze, night off)
     * to v1.2 family-friendly defaults (10h daily, 1h snooze, strict night 23:30-04:00).
     */
    private void migrateV12DefaultsIfNeeded() {
        if (sp.getBoolean(K_MIGRATED_V12, false)) return;
        SharedPreferences.Editor ed = sp.edit().putBoolean(K_MIGRATED_V12, true);
        if (!sp.contains(K_DAILY_WEEKDAY) || sp.getInt(K_DAILY_WEEKDAY, 480) == 480) {
            ed.putInt(K_DAILY_WEEKDAY, 600);
        }
        if (!sp.contains(K_SNOOZE) || sp.getInt(K_SNOOZE, 30) == 30) {
            ed.putInt(K_SNOOZE, 60);
        }
        if (!sp.contains(K_NIGHT_H) || sp.getInt(K_NIGHT_H, -1) == -1) {
            ed.putInt(K_NIGHT_H, 23).putInt(K_NIGHT_M, 30);
        }
        ed.commit();
    }

    public void saveConfig(TimerConfig cfg) {
        sp.edit()
                .putInt(K_STAGE1, cfg.stage1Min)
                .putInt(K_STAGE2, cfg.stage2Min)
                .putInt(K_DAILY_WEEKDAY, cfg.dailyWeekdayMin)
                .putInt(K_DAILY_WEEKEND, cfg.dailyWeekendMin)
                .putInt(K_SNOOZE, cfg.snoozeMin)
                .putInt(K_COOLDOWN, cfg.cooldownResetMin)
                .putBoolean(K_REST_COOLING, cfg.restActionCooling)
                .putInt(K_NIGHT_H, cfg.nightHour)
                .putInt(K_NIGHT_M, cfg.nightMin)
                .putInt(K_NIGHT_END_H, cfg.nightEndHour)
                .putInt(K_NIGHT_END_M, cfg.nightEndMin)
                .putInt(K_NIGHT_SNOOZE, cfg.nightSnoozeMin)
                .putInt(K_STAGE2_AUTO_STANDBY, cfg.stage2AutoStandbyMin)
                .putStringSet(K_WHITELIST, new HashSet<>(cfg.whitelistedPackages))
                .commit();
    }

    public TimerState loadState() {
        String today = todayKey();
        TimerState st = TimerState.fresh(sp.getString(S_DAY_KEY, today));
        st.sessionMin = sp.getInt(S_SESSION_MIN, 0);
        st.dailyMin = sp.getInt(S_DAILY_MIN, 0);
        st.lastRestDurationMin = sp.getInt(S_LAST_REST, 0);
        st.stage1ShownThisSession = sp.getBoolean(S_STAGE1_SHOWN, false);
        st.snoozeCount = sp.getInt(S_SNOOZE_COUNT, 0);
        st.snoozeUntilMs = sp.getLong(S_SNOOZE_UNTIL, 0L);
        st.screenOffAtMs = sp.getLong(S_SCREEN_OFF_AT, 0L);
        st.lastActiveAtMs = sp.getLong(S_LAST_ACTIVE_AT, 0L);
        st.thermalStatus = sp.getInt(S_THERMAL, 0);
        st.thermalSnoozeUntilMs = sp.getLong(S_THERMAL_SNOOZE, 0L);
        st.sleepTimerTargetMs = sp.getLong(S_SLEEP_TARGET, 0L);
        st.sleepTimerWarned1Min = sp.getBoolean(S_SLEEP_WARNED, false);

        String histJson = sp.getString(S_HISTORY, "{}");
        try {
            JSONObject obj = new JSONObject(histJson);
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                st.historyByDay.put(k, Math.max(0, obj.optInt(k, 0)));
            }
        } catch (Exception ignored) {
            // Corrupt JSON ignored safely
        }
        return st;
    }

    public void saveState(TimerState st, boolean sync) {
        JSONObject hist = new JSONObject();
        try {
            for (Map.Entry<String, Integer> e : st.historyByDay.entrySet()) {
                hist.put(e.getKey(), e.getValue());
            }
        } catch (Exception ignored) {
        }
        SharedPreferences.Editor ed = sp.edit()
                .putString(S_DAY_KEY, st.dayKey)
                .putInt(S_SESSION_MIN, st.sessionMin)
                .putInt(S_DAILY_MIN, st.dailyMin)
                .putInt(S_LAST_REST, st.lastRestDurationMin)
                .putBoolean(S_STAGE1_SHOWN, st.stage1ShownThisSession)
                .putInt(S_SNOOZE_COUNT, st.snoozeCount)
                .putLong(S_SNOOZE_UNTIL, st.snoozeUntilMs)
                .putLong(S_SCREEN_OFF_AT, st.screenOffAtMs)
                .putLong(S_LAST_ACTIVE_AT, st.lastActiveAtMs)
                .putInt(S_THERMAL, st.thermalStatus)
                .putLong(S_THERMAL_SNOOZE, st.thermalSnoozeUntilMs)
                .putLong(S_SLEEP_TARGET, st.sleepTimerTargetMs)
                .putBoolean(S_SLEEP_WARNED, st.sleepTimerWarned1Min)
                .putString(S_HISTORY, hist.toString());
        if (sync) {
            ed.commit();
        } else {
            ed.apply();
        }
    }

    public static String todayKey() {
        Calendar c = Calendar.getInstance();
        return formatDayKey(c);
    }

    public static String formatDayKey(Calendar c) {
        return String.format(Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    public static boolean isTodayWeekend() {
        int dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        return dow == Calendar.SATURDAY || dow == Calendar.SUNDAY;
    }

    public boolean isStandbyArmed() {
        return sp.getBoolean(SB_ARMED, false);
    }

    public void saveStandbyBackup(int origScreenOffMs, int origSleepMs) {
        sp.edit()
                .putBoolean(SB_ARMED, true)
                .putInt(SB_ORIG_SCREEN_OFF, origScreenOffMs)
                .putInt(SB_ORIG_SLEEP, origSleepMs)
                .commit();
    }

    public int getOrigScreenOffMs() {
        return sp.getInt(SB_ORIG_SCREEN_OFF, 600_000);
    }

    public int getOrigSleepMs() {
        return sp.getInt(SB_ORIG_SLEEP, 1_200_000);
    }

    public void clearStandbyBackup() {
        sp.edit()
                .putBoolean(SB_ARMED, false)
                .remove(SB_ORIG_SCREEN_OFF)
                .remove(SB_ORIG_SLEEP)
                .commit();
    }
}
