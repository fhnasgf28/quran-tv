package com.keluarga.timertv;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Build;
import android.os.Process;

import java.util.List;

/**
 * Detects current foreground package via UsageStatsManager for the "Jangan ganggu" whitelist.
 * Maintains continuity across long uninterrupted sessions (>5 min or across midnight) by
 * combining incremental UsageEvents scans with the caller's last observed package.
 */
public final class ForegroundAppDetector {
    private static final long COLD_SCAN_WINDOW_MS = 30L * 60_000L;

    private ForegroundAppDetector() {}

    @SuppressWarnings("deprecation")
    public static boolean hasUsagePermission(Context ctx) {
        try {
            AppOpsManager appOps = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            int mode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName())
                    : appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static String getForegroundPackage(Context ctx) {
        return getForegroundPackage(ctx, 0L, "");
    }

    public static String getForegroundPackage(Context ctx, long sinceMs, String cachedPkg) {
        if (!hasUsagePermission(ctx)) return "";
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return cachedPkg != null ? cachedPkg : "";
            long end = System.currentTimeMillis();
            long begin = (sinceMs > 0L && sinceMs < end)
                    ? Math.max(sinceMs - 2_000L, end - COLD_SCAN_WINDOW_MS)
                    : (end - COLD_SCAN_WINDOW_MS);

            UsageEvents events = usm.queryEvents(begin, end);
            String latestPkg = "";
            if (events != null) {
                UsageEvents.Event ev = new UsageEvents.Event();
                while (events.hasNextEvent()) {
                    events.getNextEvent(ev);
                    int type = ev.getEventType();
                    if (type == UsageEvents.Event.ACTIVITY_RESUMED
                            || type == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                        if (ev.getPackageName() != null && !ev.getPackageName().isEmpty()) {
                            latestPkg = ev.getPackageName();
                        }
                    }
                }
            }
            if (!latestPkg.isEmpty()) return latestPkg;

            // No new foreground transition since last tick: preserve cached active app
            // so uninterrupted sessions (e.g. >5 min or across midnight) never lose track.
            if (cachedPkg != null && !cachedPkg.isEmpty()) {
                return cachedPkg;
            }

            // Cold-start fallback when service just booted without prior events
            List<UsageStats> stats = usm.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY, end - COLD_SCAN_WINDOW_MS, end);
            if (stats != null) {
                long maxTime = 0L;
                for (UsageStats s : stats) {
                    if (s.getLastTimeUsed() > maxTime) {
                        maxTime = s.getLastTimeUsed();
                        latestPkg = s.getPackageName();
                    }
                }
            }
            return latestPkg != null ? latestPkg : "";
        } catch (Exception ignored) {
            return cachedPkg != null ? cachedPkg : "";
        }
    }
}
