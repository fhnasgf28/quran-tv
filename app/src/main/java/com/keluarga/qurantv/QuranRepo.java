package com.keluarga.qurantv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lightweight 100% offline Quran repository backed by verified Kemenag RI assets.
 * Loads 114 surah headers (~12 KB) once and lazily reads only the currently open surah.
 */
public final class QuranRepo {
    public static final class SurahMeta {
        public final int number;
        public final String arabic;
        public final String latin;
        public final String meaning;
        public final int ayahCount;
        public final String revelation;

        public SurahMeta(int number, String arabic, String latin, String meaning, int ayahCount, String revelation) {
            this.number = number;
            this.arabic = arabic;
            this.latin = latin;
            this.meaning = meaning;
            this.ayahCount = ayahCount;
            this.revelation = revelation;
        }
    }

    public static final class Ayah {
        public final int number;
        public final String arabic;
        public final String latin;
        public final String indonesian;

        public Ayah(int number, String arabic, String latin, String indonesian) {
            this.number = number;
            this.arabic = arabic;
            this.latin = latin;
            this.indonesian = indonesian;
        }
    }

    public static final class JuzMeta {
        public final int juz;
        public final int startSurah;
        public final int startAyah;
        public final String label;

        public JuzMeta(int juz, int startSurah, int startAyah, String label) {
            this.juz = juz;
            this.startSurah = startSurah;
            this.startAyah = startAyah;
            this.label = label;
        }
    }

    private static List<SurahMeta> sSurahs;
    private static List<JuzMeta> sJuzList;
    private static int sCachedSurahNum = -1;
    private static List<Ayah> sCachedAyahs;

    public static synchronized List<SurahMeta> getSurahs(Context ctx) {
        if (sSurahs != null) return sSurahs;
        List<SurahMeta> list = new ArrayList<>(114);
        try {
            JSONArray arr = new JSONArray(readAsset(ctx, "quran/index.json"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                list.add(new SurahMeta(
                        o.getInt("n"),
                        o.getString("ar"),
                        o.getString("la"),
                        o.getString("ar_id"),
                        o.getInt("c"),
                        o.getString("t")
                ));
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to load quran/index.json", e);
        }
        sSurahs = Collections.unmodifiableList(list);
        return sSurahs;
    }

    public static SurahMeta getSurah(Context ctx, int surahNumber) {
        List<SurahMeta> all = getSurahs(ctx);
        int idx = Math.max(0, Math.min(all.size() - 1, surahNumber - 1));
        return all.get(idx);
    }

    public static synchronized List<JuzMeta> getJuzList(Context ctx) {
        if (sJuzList != null) return sJuzList;
        List<JuzMeta> list = new ArrayList<>(30);
        try {
            JSONArray arr = new JSONArray(readAsset(ctx, "quran/juz.json"));
            for (int i = 0; i < arr.length(); i++) {
                JSONArray row = arr.getJSONArray(i);
                list.add(new JuzMeta(row.getInt(0), row.getInt(1), row.getInt(2), row.getString(3)));
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to load quran/juz.json", e);
        }
        sJuzList = Collections.unmodifiableList(list);
        return sJuzList;
    }

    public static synchronized List<Ayah> getAyahs(Context ctx, int surahNumber) {
        if (sCachedSurahNum == surahNumber && sCachedAyahs != null) {
            return sCachedAyahs;
        }
        List<Ayah> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(readAsset(ctx, "quran/s/" + surahNumber + ".json"));
            for (int i = 0; i < arr.length(); i++) {
                JSONArray row = arr.getJSONArray(i);
                list.add(new Ayah(row.getInt(0), row.getString(1), row.getString(2), row.getString(3)));
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to load surah " + surahNumber, e);
        }
        sCachedSurahNum = surahNumber;
        sCachedAyahs = Collections.unmodifiableList(list);
        return sCachedAyahs;
    }

    public static int getJuzFor(Context ctx, int surah, int ayah) {
        List<JuzMeta> juzList = getJuzList(ctx);
        int result = 1;
        for (JuzMeta j : juzList) {
            if (surah > j.startSurah || (surah == j.startSurah && ayah >= j.startAyah)) {
                result = j.juz;
            } else {
                break;
            }
        }
        return result;
    }

    public static List<SurahMeta> searchSurahs(Context ctx, String query) {
        List<SurahMeta> all = getSurahs(ctx);
        if (query == null || query.trim().isEmpty()) return all;
        String q = normalize(query);
        List<SurahMeta> out = new ArrayList<>();
        for (SurahMeta s : all) {
            if (String.valueOf(s.number).equals(q)
                    || normalize(s.latin).contains(q)
                    || normalize(s.meaning).contains(q)
                    || s.arabic.contains(query.trim())) {
                out.add(s);
            }
        }
        return out;
    }

    private static String normalize(String s) {
        return s.toLowerCase().replace("'", "").replace("-", "").replace(" ", "");
    }

    private static String readAsset(Context ctx, String path) throws Exception {
        try (InputStream is = ctx.getApplicationContext().getAssets().open(path)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toString(StandardCharsets.UTF_8.name());
        }
    }
}
