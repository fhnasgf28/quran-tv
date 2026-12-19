package com.keluarga.timertv;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * Safely triggers real OS-level Android TV hardware standby during Night Mode auto-standby
 * by temporarily shortening screen_off_timeout & sleep_timeout (15s) while a non-wakelock
 * ultra-dark screen is foreground, then restoring the TV's original timeouts immediately
 * on SCREEN_OFF, cancellation, or next boot.
 *
 * Requires zero root, zero AccessibilityService, and zero Device Admin (no uninstall lock).
 * Degrades cleanly if WRITE_SETTINGS / WRITE_SECURE_SETTINGS are not granted.
 */
public final class StandbyController {
    public static final int FAST_STANDBY_TIMEOUT_MS = 15_000;
    private static final int DEFAULT_SCREEN_OFF_MS = 600_000;
    private static final int DEFAULT_SLEEP_MS = 1_200_000;
    private static final int MIN_VALID_BACKUP_MS = 30_000;
    private static final String KEY_SLEEP_TIMEOUT = "sleep_timeout";

    private StandbyController() {}

    public static boolean canFastStandby(Context ctx) {
        try {
            boolean canWriteSys = Settings.System.canWrite(ctx);
            boolean canWriteSec = ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    == PackageManager.PERMISSION_GRANTED;
            return canWriteSys && canWriteSec;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Temporarily sets screen_off_timeout and sleep_timeout to 15s after backing up originals.
     * Returns true if fast hardware standby was armed.
     */
    public static boolean armFastStandby(Context ctx, TimerPrefs prefs) {
        if (!canFastStandby(ctx)) return false;
        try {
            ContentResolver cr = ctx.getContentResolver();
            if (!prefs.isStandbyArmed()) {
                int origScreenOff = Settings.System.getInt(
                        cr, Settings.System.SCREEN_OFF_TIMEOUT, DEFAULT_SCREEN_OFF_MS);
                int origSleep = Settings.Secure.getInt(
                        cr, KEY_SLEEP_TIMEOUT, DEFAULT_SLEEP_MS);
                if (origScreenOff < MIN_VALID_BACKUP_MS) origScreenOff = DEFAULT_SCREEN_OFF_MS;
                if (origSleep < MIN_VALID_BACKUP_MS) origSleep = DEFAULT_SLEEP_MS;
                prefs.saveStandbyBackup(origScreenOff, origSleep);
            }
            Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, FAST_STANDBY_TIMEOUT_MS);
            Settings.Secure.putInt(cr, KEY_SLEEP_TIMEOUT, FAST_STANDBY_TIMEOUT_MS);
            return true;
        } catch (Exception ignored) {
            restoreIfArmed(ctx, prefs);
            return false;
        }
    }

    /** Restores original screen_off_timeout and sleep_timeout if currently armed. */
    public static void restoreIfArmed(Context ctx, TimerPrefs prefs) {
        if (!prefs.isStandbyArmed()) return;
        int origScreenOff = prefs.getOrigScreenOffMs();
        int origSleep = prefs.getOrigSleepMs();
        if (origScreenOff < MIN_VALID_BACKUP_MS) origScreenOff = DEFAULT_SCREEN_OFF_MS;
        if (origSleep < MIN_VALID_BACKUP_MS) origSleep = DEFAULT_SLEEP_MS;
        try {
            ContentResolver cr = ctx.getContentResolver();
            if (Settings.System.canWrite(ctx)) {
                Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, origScreenOff);
            }
            if (ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    == PackageManager.PERMISSION_GRANTED) {
                Settings.Secure.putInt(cr, KEY_SLEEP_TIMEOUT, origSleep);
            }
        } catch (Exception ignored) {
        } finally {
            prefs.clearStandbyBackup();
        }
    }
}
