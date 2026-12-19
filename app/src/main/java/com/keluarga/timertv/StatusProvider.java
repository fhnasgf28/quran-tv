package com.keluarga.timertv;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import com.keluarga.timertv.core.TimerConfig;
import com.keluarga.timertv.core.TimerEngine;
import com.keluarga.timertv.core.TimerState;

/**
 * Read-only CleanYourTV Home live status panel provider (docs/modules.md game_day contract).
 * Answers content://com.keluarga.timertv.status/turns with today's usage and next-break countdown.
 */
public final class StatusProvider extends ContentProvider {
    public static final String AUTHORITY = "com.keluarga.timertv.status";
    public static final Uri TURNS_URI = Uri.parse("content://" + AUTHORITY + "/turns");

    private static final String[] COLUMNS = {
            "top_line", "word", "start_ms", "end_ms", "colour", "calendar", "turn_seconds"
    };

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        String[] cols = (projection != null && projection.length > 0) ? projection : COLUMNS;
        MatrixCursor c = new MatrixCursor(cols);
        if (getContext() == null) return c;
        if (uri != null && uri.getPath() != null && !"/turns".equals(uri.getPath())) {
            return c;
        }

        TimerPrefs prefs = new TimerPrefs(getContext());
        TimerConfig cfg = prefs.loadConfig();
        TimerState st = prefs.loadState();
        // Ensure stale yesterday state rolls over cleanly even before the first 60s tick.
        TimerEngine.syncDay(st, TimerPrefs.todayKey());
        boolean weekend = TimerPrefs.isTodayWeekend();

        long now = System.currentTimeMillis();
        long sleepRemMs = TimerEngine.sleepTimerRemainingMs(st, now);
        int remainMin = TimerEngine.minutesUntilNextBreak(st, cfg, weekend, now);

        long startMs;
        long endMs;
        int barColor = TimerPalette.AMBER;
        String word;

        if (sleepRemMs > 0L) {
            // Prioritize live Sleep Timer countdown on CleanYourTV Home clock card!
            startMs = st.sleepTimerTargetMs;
            endMs = startMs + 15L * 60_000L;
            word = "Mati otomatis";
            barColor = sleepRemMs <= 5L * 60_000L ? TimerPalette.ALERT : TimerPalette.AMBER;
        } else {
            // When remainMin == 0, startMs <= now < endMs triggers CleanYourTV GameDay "Live now".
            startMs = (remainMin == 0) ? (now - 1_000L) : (now + remainMin * 60_000L);
            endMs = (remainMin == 0) ? (now + 30L * 60_000L) : (startMs + 30L * 60_000L);
            if (st.thermalStatus >= TimerEngine.THERMAL_MODERATE || remainMin == 0) {
                barColor = TimerPalette.ALERT;
            }
            word = remainMin == 0 ? "Waktunya jeda" : "Jeda berikutnya";
        }

        String topLine = "Timer TV  ·  " + TimerEngine.formatHm(st.dailyMin) + " hari ini";

        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            String col = cols[i];
            if ("top_line".equals(col)) row[i] = topLine;
            else if ("word".equals(col)) row[i] = word;
            else if ("start_ms".equals(col)) row[i] = startMs;
            else if ("end_ms".equals(col)) row[i] = endMs;
            else if ("colour".equals(col)) row[i] = barColor;
            else if ("calendar".equals(col)) row[i] = "timertv";
            else if ("turn_seconds".equals(col)) row[i] = 30;
            else row[i] = null;
        }
        c.addRow(row);
        return c;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.dir/vnd.keluarga.timertv.turns";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) { return null; }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
