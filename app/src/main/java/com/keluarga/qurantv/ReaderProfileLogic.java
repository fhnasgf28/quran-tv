package com.keluarga.qurantv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Pure JVM domain logic for multi-reader Last Read profiles (e.g. Bapak, Ibu, + custom family readers).
 */
public final class ReaderProfileLogic {
    public static final String ID_BAPAK = "bapak";
    public static final String ID_IBU = "ibu";
    public static final int MAX_PROFILES = 5;
    public static final int MAX_NAME_LEN = 18;

    public static final class Profile {
        public final String id;
        public final String name;
        public final int surah;
        public final int ayah;
        public final boolean hasPosition;
        public final long updatedAtMs;
        public final boolean removable;

        public Profile(String id, String name, int surah, int ayah,
                       boolean hasPosition, long updatedAtMs, boolean removable) {
            this.id = id;
            this.name = name;
            this.surah = clampSurah(surah);
            this.ayah = Math.max(1, ayah);
            this.hasPosition = hasPosition;
            this.updatedAtMs = Math.max(0L, updatedAtMs);
            this.removable = removable;
        }

        public Profile withPosition(int newSurah, int newAyah, long nowMs) {
            return new Profile(id, name, newSurah, newAyah, true, nowMs, removable);
        }

        public String initial() {
            if (name == null || name.isEmpty()) return "?";
            return name.substring(0, 1).toUpperCase(Locale.ROOT);
        }
    }

    private ReaderProfileLogic() {}

    public static int clampSurah(int surah) {
        return Math.max(1, Math.min(114, surah));
    }

    public static String normalizeName(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim().replaceAll("\\s+", " ");
        if (cleaned.length() > MAX_NAME_LEN) {
            cleaned = cleaned.substring(0, MAX_NAME_LEN).trim();
        }
        return cleaned;
    }

    /**
     * Seeds default Bapak & Ibu profiles, migrating any pre-existing single Last Read into Bapak.
     */
    public static List<Profile> seedInitial(boolean legacyHasLast, int legacySurah, int legacyAyah, long nowMs) {
        List<Profile> list = new ArrayList<>();
        if (legacyHasLast) {
            list.add(new Profile(ID_BAPAK, "Bapak", legacySurah, legacyAyah, true, nowMs, false));
        } else {
            list.add(new Profile(ID_BAPAK, "Bapak", 1, 1, false, 0L, false));
        }
        list.add(new Profile(ID_IBU, "Ibu", 1, 1, false, 0L, false));
        return Collections.unmodifiableList(list);
    }

    public static Profile findById(List<Profile> list, String id) {
        if (list == null || id == null) return null;
        for (Profile p : list) {
            if (id.equals(p.id)) return p;
        }
        return null;
    }

    public static List<Profile> savePosition(List<Profile> list, String profileId,
                                             int surah, int ayah, long nowMs) {
        List<Profile> out = new ArrayList<>(list.size());
        boolean updated = false;
        for (Profile p : list) {
            if (p.id.equals(profileId)) {
                out.add(p.withPosition(surah, ayah, nowMs));
                updated = true;
            } else {
                out.add(p);
            }
        }
        if (!updated && !out.isEmpty()) {
            // Fallback to first profile (Bapak) if target ID wasn't found.
            out.set(0, out.get(0).withPosition(surah, ayah, nowMs));
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * Adds a custom reader profile if under MAX_PROFILES and name is non-blank & unique.
     * Returns null when rejected so caller can show a polite validation message.
     */
    public static List<Profile> tryAddProfile(List<Profile> list, String rawName, long nowMs) {
        if (list == null || list.size() >= MAX_PROFILES) return null;
        String name = normalizeName(rawName);
        if (name.isEmpty()) return null;

        for (Profile p : list) {
            if (p.name.equalsIgnoreCase(name)) {
                return null;
            }
        }

        String id = "p_" + nowMs;
        int suffix = 1;
        while (findById(list, id) != null) {
            id = "p_" + nowMs + "_" + suffix++;
        }

        List<Profile> out = new ArrayList<>(list.size() + 1);
        out.addAll(list);
        out.add(new Profile(id, name, 1, 1, false, 0L, true));
        return Collections.unmodifiableList(out);
    }

    /** Removes a removable custom profile; default Bapak & Ibu are protected from deletion. */
    public static List<Profile> removeProfile(List<Profile> list, String profileId) {
        List<Profile> out = new ArrayList<>(list.size());
        for (Profile p : list) {
            if (p.id.equals(profileId) && p.removable) {
                continue;
            }
            out.add(p);
        }
        return Collections.unmodifiableList(out);
    }

    /** Returns the most recently updated profile that has a saved position, or null if none saved. */
    public static Profile mostRecentSaved(List<Profile> list) {
        if (list == null) return null;
        Profile best = null;
        for (Profile p : list) {
            if (!p.hasPosition) continue;
            if (best == null || p.updatedAtMs > best.updatedAtMs) {
                best = p;
            }
        }
        return best;
    }

    /** Returns all profiles that have an explicitly saved position, preserving display order. */
    public static List<Profile> savedProfiles(List<Profile> list) {
        List<Profile> out = new ArrayList<>();
        if (list == null) return out;
        for (Profile p : list) {
            if (p.hasPosition) out.add(p);
        }
        return out;
    }
}
