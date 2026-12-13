package com.keluarga.qurantv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Safe synchronous flash persistence for Last Read, Bookmarks, Display & Auto-Scroll settings.
 * Uses commit() on explicit saves so Bapak's Last Read survives sudden power cuts or reboots.
 */
public final class Prefs {
    private static final String FILE = "quran_tv_prefs";
    private static final String K_LAST_SURAH = "last_surah";
    private static final String K_LAST_AYAH = "last_ayah";
    private static final String K_HAS_LAST = "has_last_read";
    private static final String K_EXPLICIT_LAST = "explicit_last_read";
    private static final String K_PROFILES = "reader_profiles_json";
    private static final String K_ACTIVE_PROFILE = "active_profile_id";
    private static final String K_BOOKMARKS = "bookmarks_json";
    private static final String K_ARABIC_PX = "arabic_size_px";
    private static final String K_SCROLL_SPEED = "autoscroll_speed"; // 0=Lambat, 1=Sedang, 2=Cepat
    private static final String K_DARK_MODE = "dark_mode";
    private static final String K_SHOW_LATIN = "show_latin";
    private static final String K_SHOW_TRANS = "show_translation";
    private static final String K_CITY_INDEX = "city_index";
    private static final String K_DOA_FAVORITES = "doa_favorites_json";

    public static final int SIZE_MEDIUM = 64; // 32 sp on xhdpi TV
    public static final int SIZE_LARGE = 76;  // 38 sp on xhdpi TV (default)
    public static final int SIZE_XLARGE = 92; // 46 sp on xhdpi TV

    public static final int SPEED_SLOW = 0;   // 0.6x
    public static final int SPEED_MEDIUM = 1; // 1.0x (default)
    public static final int SPEED_FAST = 2;   // 1.5x

    public static final class Bookmark {
        public final int surah;
        public final int ayah;
        public final long savedAt;

        public Bookmark(int surah, int ayah, long savedAt) {
            this.surah = surah;
            this.ayah = ayah;
            this.savedAt = savedAt;
        }
    }

    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public boolean hasLastRead() {
        return ReaderProfileLogic.mostRecentSaved(getProfiles()) != null
                || sp.getBoolean(K_HAS_LAST, false);
    }

    public int getLastSurah() {
        ReaderProfileLogic.Profile recent = ReaderProfileLogic.mostRecentSaved(getProfiles());
        if (recent != null) return recent.surah;
        return Math.max(1, Math.min(114, sp.getInt(K_LAST_SURAH, 1)));
    }

    public int getLastAyah() {
        ReaderProfileLogic.Profile recent = ReaderProfileLogic.mostRecentSaved(getProfiles());
        if (recent != null) return recent.ayah;
        return Math.max(1, sp.getInt(K_LAST_AYAH, 1));
    }

    public List<ReaderProfileLogic.Profile> getProfiles() {
        if (!sp.contains(K_PROFILES)) {
            List<ReaderProfileLogic.Profile> seeded = ReaderProfileLogic.seedInitial(
                    sp.getBoolean(K_HAS_LAST, false),
                    sp.getInt(K_LAST_SURAH, 1),
                    sp.getInt(K_LAST_AYAH, 1),
                    System.currentTimeMillis());
            saveProfiles(seeded);
            return seeded;
        }
        List<ReaderProfileLogic.Profile> list = new ArrayList<>();
        String raw = sp.getString(K_PROFILES, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String id = o.optString("id", "");
                String name = o.optString("n", "");
                if (id.isEmpty() || name.isEmpty()) continue;
                list.add(new ReaderProfileLogic.Profile(
                        id,
                        name,
                        o.optInt("s", 1),
                        o.optInt("a", 1),
                        o.optBoolean("h", false),
                        o.optLong("t", 0L),
                        o.optBoolean("r", !ReaderProfileLogic.ID_BAPAK.equals(id)
                                && !ReaderProfileLogic.ID_IBU.equals(id))
                ));
            }
        } catch (Exception ignored) {
        }
        if (list.isEmpty()) {
            List<ReaderProfileLogic.Profile> seeded = ReaderProfileLogic.seedInitial(
                    sp.getBoolean(K_HAS_LAST, false),
                    sp.getInt(K_LAST_SURAH, 1),
                    sp.getInt(K_LAST_AYAH, 1),
                    System.currentTimeMillis());
            saveProfiles(seeded);
            return seeded;
        }
        return list;
    }

    public ReaderProfileLogic.Profile getProfile(String profileId) {
        return ReaderProfileLogic.findById(getProfiles(), profileId);
    }

    public String getActiveProfileId() {
        String id = sp.getString(K_ACTIVE_PROFILE, ReaderProfileLogic.ID_BAPAK);
        List<ReaderProfileLogic.Profile> all = getProfiles();
        if (ReaderProfileLogic.findById(all, id) != null) return id;
        return all.isEmpty() ? ReaderProfileLogic.ID_BAPAK : all.get(0).id;
    }

    public void setActiveProfileId(String profileId) {
        if (profileId == null || profileId.isEmpty()) return;
        sp.edit().putString(K_ACTIVE_PROFILE, profileId).commit();
    }

    /** Explicit multi-reader save from OK menu — synchronously flushed via commit(). */
    public boolean saveLastReadForProfile(String profileId, int surah, int ayah) {
        int safeSurah = ReaderProfileLogic.clampSurah(surah);
        int safeAyah = Math.max(1, ayah);
        List<ReaderProfileLogic.Profile> updated = ReaderProfileLogic.savePosition(
                getProfiles(), profileId, safeSurah, safeAyah, System.currentTimeMillis());
        ReaderProfileLogic.Profile target = ReaderProfileLogic.findById(updated, profileId);
        String resolvedId = target != null ? target.id : updated.get(0).id;
        return sp.edit()
                .putString(K_PROFILES, encodeProfiles(updated))
                .putString(K_ACTIVE_PROFILE, resolvedId)
                .putInt(K_LAST_SURAH, safeSurah)
                .putInt(K_LAST_AYAH, safeAyah)
                .putBoolean(K_HAS_LAST, true)
                .putBoolean(K_EXPLICIT_LAST, true)
                .commit();
    }

    /** Adds a custom reader profile (max 5, unique non-blank name). Returns created profile or null. */
    public ReaderProfileLogic.Profile addProfile(String rawName) {
        List<ReaderProfileLogic.Profile> updated = ReaderProfileLogic.tryAddProfile(
                getProfiles(), rawName, System.currentTimeMillis());
        if (updated == null) return null;
        saveProfiles(updated);
        return updated.get(updated.size() - 1);
    }

    /** Removes a custom removable profile; default Bapak & Ibu stay protected. */
    public boolean removeProfile(String profileId) {
        List<ReaderProfileLogic.Profile> before = getProfiles();
        List<ReaderProfileLogic.Profile> after = ReaderProfileLogic.removeProfile(before, profileId);
        if (after.size() == before.size()) return false;
        SharedPreferences.Editor ed = sp.edit().putString(K_PROFILES, encodeProfiles(after));
        if (profileId != null && profileId.equals(sp.getString(K_ACTIVE_PROFILE, ""))) {
            ed.putString(K_ACTIVE_PROFILE, after.get(0).id);
        }
        return ed.commit();
    }

    private void saveProfiles(List<ReaderProfileLogic.Profile> list) {
        sp.edit().putString(K_PROFILES, encodeProfiles(list)).commit();
    }

    private static String encodeProfiles(List<ReaderProfileLogic.Profile> list) {
        JSONArray arr = new JSONArray();
        try {
            for (ReaderProfileLogic.Profile p : list) {
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("n", p.name);
                o.put("s", p.surah);
                o.put("a", p.ayah);
                o.put("h", p.hasPosition);
                o.put("t", p.updatedAtMs);
                o.put("r", p.removable);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        return arr.toString();
    }

    /** Explicit save from OK menu (legacy wrapper delegates to active profile). */
    public boolean saveLastReadExplicit(int surah, int ayah) {
        return saveLastReadForProfile(getActiveProfileId(), surah, ayah);
    }

    /**
     * Safety auto-save when leaving reader ONLY if no reader has ever locked an explicit save yet,
     * so browsing casually never overwrites Bapak's or Ibu's saved position.
     */
    public void saveLastReadAutoFallback(int surah, int ayah) {
        if (!sp.getBoolean(K_EXPLICIT_LAST, false)
                && ReaderProfileLogic.mostRecentSaved(getProfiles()) == null) {
            int safeSurah = ReaderProfileLogic.clampSurah(surah);
            int safeAyah = Math.max(1, ayah);
            List<ReaderProfileLogic.Profile> updated = ReaderProfileLogic.savePosition(
                    getProfiles(), ReaderProfileLogic.ID_BAPAK, safeSurah, safeAyah, System.currentTimeMillis());
            sp.edit()
                    .putString(K_PROFILES, encodeProfiles(updated))
                    .putInt(K_LAST_SURAH, safeSurah)
                    .putInt(K_LAST_AYAH, safeAyah)
                    .putBoolean(K_HAS_LAST, true)
                    .commit();
        }
    }

    public List<Bookmark> getBookmarks() {
        List<Bookmark> list = new ArrayList<>();
        String raw = sp.getString(K_BOOKMARKS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                list.add(new Bookmark(o.optInt("s", 1), o.optInt("a", 1), o.optLong("t", 0)));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public boolean isBookmarked(int surah, int ayah) {
        for (Bookmark b : getBookmarks()) {
            if (b.surah == surah && b.ayah == ayah) return true;
        }
        return false;
    }

    /** Returns true if added, false if removed. */
    public boolean toggleBookmark(int surah, int ayah) {
        List<Bookmark> list = getBookmarks();
        int found = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).surah == surah && list.get(i).ayah == ayah) {
                found = i;
                break;
            }
        }
        boolean added;
        if (found >= 0) {
            list.remove(found);
            added = false;
        } else {
            list.add(0, new Bookmark(surah, ayah, System.currentTimeMillis()));
            added = true;
        }
        saveBookmarks(list);
        return added;
    }

    public void removeBookmark(int surah, int ayah) {
        List<Bookmark> list = getBookmarks();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).surah == surah && list.get(i).ayah == ayah) {
                list.remove(i);
            }
        }
        saveBookmarks(list);
    }

    private void saveBookmarks(List<Bookmark> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Bookmark b : list) {
                JSONObject o = new JSONObject();
                o.put("s", b.surah);
                o.put("a", b.ayah);
                o.put("t", b.savedAt);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        sp.edit().putString(K_BOOKMARKS, arr.toString()).commit();
    }

    public int getArabicSizePx() {
        int v = sp.getInt(K_ARABIC_PX, SIZE_LARGE);
        if (v != SIZE_MEDIUM && v != SIZE_LARGE && v != SIZE_XLARGE) return SIZE_LARGE;
        return v;
    }

    public void setArabicSizePx(int px) {
        sp.edit().putInt(K_ARABIC_PX, px).commit();
    }

    public float getArabicSizeSp() {
        return getArabicSizePx() / 2f;
    }

    public int getAutoScrollSpeed() {
        int v = sp.getInt(K_SCROLL_SPEED, SPEED_MEDIUM);
        return Math.max(SPEED_SLOW, Math.min(SPEED_FAST, v));
    }

    public void setAutoScrollSpeed(int speed) {
        sp.edit().putInt(K_SCROLL_SPEED, Math.max(SPEED_SLOW, Math.min(SPEED_FAST, speed))).commit();
    }

    /** Speed in dp per second for smooth 60fps Choreographer auto-scrolling on 43" TV. */
    public static float scrollDpPerSecond(int speed) {
        switch (speed) {
            case SPEED_SLOW: return 15f;
            case SPEED_FAST: return 38f;
            case SPEED_MEDIUM:
            default: return 25f;
        }
    }

    public static String speedLabel(int speed) {
        switch (speed) {
            case SPEED_SLOW: return "Lambat 0.6×";
            case SPEED_FAST: return "Cepat 1.5×";
            case SPEED_MEDIUM:
            default: return "Sedang 1.0×";
        }
    }

    public static String speedShortLabel(int speed) {
        switch (speed) {
            case SPEED_SLOW: return "Lambat";
            case SPEED_FAST: return "Cepat";
            case SPEED_MEDIUM:
            default: return "Sedang";
        }
    }

    public boolean isDarkMode() {
        return sp.getBoolean(K_DARK_MODE, true);
    }

    public void setDarkMode(boolean dark) {
        sp.edit().putBoolean(K_DARK_MODE, dark).commit();
    }

    public boolean isShowLatin() {
        return sp.getBoolean(K_SHOW_LATIN, false);
    }

    public void setShowLatin(boolean show) {
        sp.edit().putBoolean(K_SHOW_LATIN, show).commit();
    }

    public boolean isShowTranslation() {
        return sp.getBoolean(K_SHOW_TRANS, true);
    }

    public void setShowTranslation(boolean show) {
        sp.edit().putBoolean(K_SHOW_TRANS, show).commit();
    }

    public int getCityIndex() {
        int idx = sp.getInt(K_CITY_INDEX, 0);
        if (idx < 0 || idx >= IndonesianCities.ALL.length) return 0;
        return idx;
    }

    public void setCityIndex(int idx) {
        if (idx < 0 || idx >= IndonesianCities.ALL.length) idx = 0;
        sp.edit().putInt(K_CITY_INDEX, idx).commit();
    }

    public Set<String> getDoaFavorites() {
        Set<String> set = new LinkedHashSet<>();
        if (!sp.contains(K_DOA_FAVORITES)) {
            // Seed 3 helpful family favorites on first launch (user can star/unstar freely)
            set.addAll(Arrays.asList("sunnah_tahajjud", "sunnah_dhuha", "keluarga_orang_tua"));
            saveDoaFavorites(set);
            return set;
        }
        String raw = sp.getString(K_DOA_FAVORITES, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String id = arr.optString(i, "").trim();
                if (!id.isEmpty()) set.add(id);
            }
        } catch (Exception ignored) {
        }
        return set;
    }

    public boolean isDoaFavorite(String doaId) {
        return doaId != null && !doaId.isEmpty() && getDoaFavorites().contains(doaId);
    }

    /** Returns true if added to favorites, false if removed. */
    public boolean toggleDoaFavorite(String doaId) {
        if (doaId == null || doaId.isEmpty()) return false;
        Set<String> set = getDoaFavorites();
        boolean added;
        if (set.contains(doaId)) {
            set.remove(doaId);
            added = false;
        } else {
            set.add(doaId);
            added = true;
        }
        saveDoaFavorites(set);
        return added;
    }

    private void saveDoaFavorites(Set<String> set) {
        JSONArray arr = new JSONArray();
        for (String id : set) {
            arr.put(id);
        }
        sp.edit().putString(K_DOA_FAVORITES, arr.toString()).commit();
    }
}
