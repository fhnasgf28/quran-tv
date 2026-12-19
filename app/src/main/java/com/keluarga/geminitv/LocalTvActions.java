package com.keluarga.geminitv;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;

import java.util.Locale;

/**
 * Fast on-device intent matcher for local TV actions.
 * Runs before calling Gemini API so simple TV commands execute instantaneously with 0 quota usage.
 */
public final class LocalTvActions {

    public static final String PKG_QURAN_TV = "com.keluarga.qurantv";
    public static final String PKG_TIMER_TV = "com.keluarga.timertv";
    public static final String PKG_YOUTUBE_TV = "com.google.android.youtube.tv";

    public enum ActionType {
        OPEN_QURAN,
        OPEN_TIMER,
        OPEN_YOUTUBE,
        SEARCH_YOUTUBE,
        VOLUME_UP,
        VOLUME_DOWN,
        VOLUME_MUTE,
        OPEN_SETTINGS
    }

    public static final class Action {
        public final ActionType type;
        public final String query;
        public final String confirmationText;

        public Action(ActionType type, String query, String confirmationText) {
            this.type = type;
            this.query = query;
            this.confirmationText = confirmationText;
        }
    }

    private LocalTvActions() {}

    public static Action detect(String rawPrompt) {
        if (rawPrompt == null) {
            return null;
        }
        String clean = rawPrompt.trim();
        if (clean.isEmpty()) {
            return null;
        }
        String lower = clean.toLowerCase(Locale.ROOT);
        String normalized = lower
                .replace("'", "")
                .replace("\u2019", "")
                .replace("-", " ")
                .replaceAll("\\s+", " ")
                .trim();

        // Open Al-Qur'an TV
        if (matchesAny(normalized, "buka al quran", "buka alquran", "buka quran", "mau ngaji", "buka ngaji")) {
            return new Action(ActionType.OPEN_QURAN, "", "Membuka aplikasi Al-Qur'an TV.");
        }

        // Open Timer TV
        if (matchesAny(normalized, "buka timer tv", "buka timer", "cek timer tv", "cek durasi tv")) {
            return new Action(ActionType.OPEN_TIMER, "", "Membuka aplikasi Timer TV.");
        }

        // Search or play on YouTube TV
        if (lower.contains("youtube") || lower.contains("yutub")) {
            if (lower.equals("buka youtube") || lower.equals("buka youtube tv") || lower.equals("youtube")) {
                return new Action(ActionType.OPEN_YOUTUBE, "", "Membuka YouTube TV.");
            }
            String q = extractYouTubeQuery(clean);
            if (!q.isEmpty()) {
                return new Action(ActionType.SEARCH_YOUTUBE, q, "Mencari \"" + q + "\" di YouTube TV.");
            }
            return new Action(ActionType.OPEN_YOUTUBE, "", "Membuka YouTube TV.");
        }

        // Volume controls
        if (matchesAny(lower, "besarkan suara", "keraskan suara", "naikkan volume", "volume naik", "tambah suara")) {
            return new Action(ActionType.VOLUME_UP, "", "Volume TV dinaikkan.");
        }
        if (matchesAny(lower, "kecilkan suara", "pelankan suara", "turunkan volume", "volume turun", "kurangi suara")) {
            return new Action(ActionType.VOLUME_DOWN, "", "Volume TV diturunkan.");
        }
        if (matchesAny(lower, "bisukan suara", "matikan suara", "mute tv", "diamkan tv")) {
            return new Action(ActionType.VOLUME_MUTE, "", "Suara TV dibisukan.");
        }

        // Open Gemini TV settings
        if (matchesAny(lower, "buka pengaturan gemini", "pengaturan gemini", "ganti model gemini")) {
            return new Action(ActionType.OPEN_SETTINGS, "", "Membuka Pengaturan Gemini TV.");
        }

        return null;
    }

    public static String extractYouTubeQuery(String rawPrompt) {
        String s = rawPrompt.trim();
        String lower = s.toLowerCase(Locale.ROOT);
        String[] prefixes = new String[] {
                "putar video ", "putarkan video ", "putar ", "putarkan ",
                "cari video ", "carikan video ", "cari ", "carikan ",
                "tonton ", "buka youtube cari ", "buka youtube "
        };
        for (String p : prefixes) {
            if (lower.startsWith(p)) {
                s = s.substring(p.length()).trim();
                lower = s.toLowerCase(Locale.ROOT);
                break;
            }
        }
        String[] suffixes = new String[] {
                " di youtube tv", " di youtube", " pada youtube", " youtube tv", " youtube",
                " di yutub", " yutub"
        };
        for (String suf : suffixes) {
            if (lower.endsWith(suf)) {
                s = s.substring(0, s.length() - suf.length()).trim();
                lower = s.toLowerCase(Locale.ROOT);
                break;
            }
        }
        return s.trim();
    }

    public static String execute(Context context, Action action) {
        if (action == null || context == null) {
            return "";
        }
        switch (action.type) {
            case OPEN_QURAN:
                return launchPackage(context, PKG_QURAN_TV, "Al-Qur'an TV");
            case OPEN_TIMER:
                return launchPackage(context, PKG_TIMER_TV, "Timer TV");
            case OPEN_YOUTUBE:
                return launchPackage(context, PKG_YOUTUBE_TV, "YouTube TV");
            case SEARCH_YOUTUBE:
                return searchYouTube(context, action.query);
            case VOLUME_UP:
                return adjustVolume(context, AudioManager.ADJUST_RAISE, "Volume TV sudah dinaikkan.");
            case VOLUME_DOWN:
                return adjustVolume(context, AudioManager.ADJUST_LOWER, "Volume TV sudah diturunkan.");
            case VOLUME_MUTE:
                return adjustVolume(context, AudioManager.ADJUST_TOGGLE_MUTE, "Status bisu TV diubah.");
            case OPEN_SETTINGS:
                Intent sIntent = new Intent(context, SettingsActivity.class);
                sIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(sIntent);
                return action.confirmationText;
            default:
                return "";
        }
    }

    private static String launchPackage(Context ctx, String pkg, String appLabel) {
        Intent launch = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        if (launch == null) {
            launch = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        }
        if (launch == null) {
            return "Aplikasi " + appLabel + " belum terpasang di TV ini.";
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(launch);
        return "Membuka " + appLabel + ".";
    }

    private static String searchYouTube(Context ctx, String query) {
        try {
            Uri uri = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query));
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            intent.setPackage(PKG_YOUTUBE_TV);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            return "Mencari \"" + query + "\" di YouTube TV.";
        } catch (Exception ignored) {
            try {
                Intent fallback = new Intent(Intent.ACTION_SEARCH);
                fallback.setPackage(PKG_YOUTUBE_TV);
                fallback.putExtra("query", query);
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(fallback);
                return "Mencari \"" + query + "\" di YouTube TV.";
            } catch (Exception e2) {
                return launchPackage(ctx, PKG_YOUTUBE_TV, "YouTube TV");
            }
        }
    }

    private static String adjustVolume(Context ctx, int direction, String okMsg) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) {
            return "Audio TV tidak tersedia.";
        }
        int steps = (direction == AudioManager.ADJUST_TOGGLE_MUTE) ? 1 : 2;
        for (int i = 0; i < steps; i++) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
        }
        return okMsg;
    }

    private static boolean matchesAny(String text, String... phrases) {
        for (String p : phrases) {
            if (text.contains(p)) {
                return true;
            }
        }
        return false;
    }
}
