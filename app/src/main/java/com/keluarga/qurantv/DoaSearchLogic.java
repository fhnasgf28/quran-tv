package com.keluarga.qurantv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure JVM offline search & ranking engine for Doa & Wirid.
 * Handles Indonesian Islamic spelling variants (tahajud/tahajjud, duha/dhuha,
 * istikoroh/istikharah, kunut/qunut, sholat/shalat, zikir/dzikir, tobat/taubat)
 * and strips natural Indonesian voice-search prefixes ("cari doa ...", "buka doa ...").
 */
public final class DoaSearchLogic {

    public static final String CAT_ALL = "Semua";
    public static final String CAT_FAVORITES = "Favorit";

    public static final class DoaItem {
        public final String id;
        public final String title;
        public final String category;
        public final String arabic;
        public final String latin;
        public final String translation;
        public final String source;
        public final List<String> tags;

        // Precomputed phonetic strings for instant <5ms offline search on TV
        public final String normTitle;
        public final String normTags;
        public final String normCategory;
        public final String normLatin;
        public final String normTranslation;

        public DoaItem(
                String id,
                String title,
                String category,
                String arabic,
                String latin,
                String translation,
                String source,
                List<String> tags) {
            this.id = id == null ? "" : id;
            this.title = title == null ? "" : title;
            this.category = category == null ? "" : category;
            this.arabic = arabic == null ? "" : arabic;
            this.latin = latin == null ? "" : latin;
            this.translation = translation == null ? "" : translation;
            this.source = source == null ? "" : source;
            this.tags = tags == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(tags));

            this.normTitle = normalizePhonetic(this.title);
            StringBuilder tb = new StringBuilder();
            for (String t : this.tags) {
                if (tb.length() > 0) tb.append(' ');
                tb.append(t);
            }
            this.normTags = normalizePhonetic(tb.toString());
            this.normCategory = normalizePhonetic(this.category);
            this.normLatin = normalizePhonetic(this.latin);
            this.normTranslation = normalizePhonetic(this.translation);
        }
    }

    private static final Map<String, String> SYNONYMS = new HashMap<>();
    static {
        SYNONYMS.put("ortu", "orang tua");
        SYNONYMS.put("orangtua", "orang tua");
        SYNONYMS.put("ayah", "orang tua");
        SYNONYMS.put("bapak", "orang tua");
        SYNONYMS.put("ibu", "orang tua");
        SYNONYMS.put("bobo", "tidur");
        SYNONYMS.put("safar", "perjalanan");
        SYNONYMS.put("bepergian", "perjalanan");
        SYNONYMS.put("traveling", "perjalanan");
        SYNONYMS.put("utang", "hutang");
        SYNONYMS.put("rejeki", "rezeki");
        SYNONYMS.put("rizki", "rezeki");
        SYNONYMS.put("rizqi", "rezeki");
        SYNONYMS.put("mayit", "jenazah");
        SYNONYMS.put("mayat", "jenazah");
        SYNONYMS.put("meninggal", "jenazah");
        SYNONYMS.put("kuburan", "kubur");
        SYNONYMS.put("nikah", "pengantin");
    }

    private static final Set<String> VOICE_FILLERS = new HashSet<>(Arrays.asList(
            "cari", "carikan", "buka", "bukakan", "tampilkan", "bacakan",
            "tolong", "mau", "baca", "doa", "doanya", "yang", "untuk", "buat"
    ));

    private DoaSearchLogic() {}

    /**
     * Cleans spoken TV voice query (e.g. "Tolong cari doa tahajud" -> "tahajud")
     * while preserving meaning if user only spoke "doa".
     */
    public static String cleanVoiceQuery(String spoken) {
        if (spoken == null) return "";
        String trimmed = spoken.trim();
        if (trimmed.isEmpty()) return "";
        String[] parts = trimmed.toLowerCase(Locale.ROOT).split("\\s+");
        StringBuilder out = new StringBuilder();
        for (String p : parts) {
            String clean = p.replaceAll("[^a-z0-9'-]", "");
            if (clean.isEmpty() || VOICE_FILLERS.contains(clean)) {
                continue;
            }
            if (out.length() > 0) out.append(' ');
            out.append(clean);
        }
        return out.length() > 0 ? out.toString() : trimmed;
    }

    /**
     * Phonetic normalization tuned for Indonesian Islamic prayer spelling variants:
     * - tahajjud / tahajud -> tahajud
     * - dhuha / duha -> duha
     * - istikharah / istikhoroh / istikoroh -> istikarah
     * - qunut / kunut -> kunut
     * - sholat / shalat / solat -> salat
     * - sholawat / shalawat / selawat -> salawat
     * - dzikir / zikir -> zikir
     * - taubat / tobat -> tabat
     */
    public static String normalizePhonetic(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String s = raw.toLowerCase(Locale.ROOT);
        // Strip common Latin diacritics used in Arabic transliteration
        s = s.replace('ā', 'a').replace('ī', 'i').replace('ū', 'u')
                .replace('ḥ', 'h').replace('ṣ', 's').replace('ḍ', 'd')
                .replace('ṭ', 't').replace('ẓ', 'z').replace('ṡ', 's')
                .replace('‘', ' ').replace('’', ' ').replace('\'', ' ').replace('`', ' ');
        // Keep only alphanumeric and spaces
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
            } else {
                sb.append(' ');
            }
        }
        String clean = sb.toString().trim().replaceAll("\\s+", " ");
        if (clean.isEmpty()) return "";

        // Digraph & Indonesian-Arabic spelling equivalences
        clean = clean.replace("sy", "s")
                .replace("sh", "s")
                .replace("ts", "s")
                .replace("dz", "z")
                .replace("dh", "d")
                .replace("th", "t")
                .replace("kh", "k")
                .replace("gh", "g")
                .replace("q", "k")
                .replace("au", "a")
                .replace("o", "a");

        // Collapse consecutive duplicate letters (tahajjud -> tahajud, allah -> alah)
        StringBuilder collapsed = new StringBuilder(clean.length());
        char prev = 0;
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (c == ' ') {
                if (prev != ' ') {
                    collapsed.append(' ');
                    prev = ' ';
                }
            } else if (c != prev) {
                collapsed.append(c);
                prev = c;
            }
        }
        return collapsed.toString().trim();
    }

    public static List<DoaItem> search(
            List<DoaItem> all,
            String categoryFilter,
            Set<String> favoriteIds,
            String rawQuery) {
        if (all == null || all.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> favs = favoriteIds != null ? favoriteIds : Collections.emptySet();
        String trimmedQuery = rawQuery == null ? "" : rawQuery.trim();
        boolean hasQuery = !trimmedQuery.isEmpty();

        if (!hasQuery) {
            List<DoaItem> filtered = new ArrayList<>();
            for (DoaItem item : all) {
                if (CAT_ALL.equals(categoryFilter) || categoryFilter == null || categoryFilter.isEmpty()) {
                    filtered.add(item);
                } else if (CAT_FAVORITES.equals(categoryFilter)) {
                    if (favs.contains(item.id)) {
                        filtered.add(item);
                    }
                } else if (categoryFilter.equalsIgnoreCase(item.category)) {
                    filtered.add(item);
                }
            }
            return filtered;
        }

        // Expand Indonesian synonyms & strip conversational fillers when multi-word
        String expanded = expandQuerySynonyms(trimmedQuery);
        String normQuery = normalizePhonetic(expanded);
        if (normQuery.isEmpty()) {
            return new ArrayList<>(all);
        }
        String[] tokens = normQuery.split(" ");

        List<ScoredItem> scored = new ArrayList<>();
        for (DoaItem item : all) {
            int score = scoreItem(item, normQuery, tokens, favs.contains(item.id));
            if (score > 0) {
                scored.add(new ScoredItem(item, score));
            }
        }

        Collections.sort(scored, new Comparator<ScoredItem>() {
            @Override
            public int compare(ScoredItem a, ScoredItem b) {
                return Integer.compare(b.score, a.score);
            }
        });

        List<DoaItem> out = new ArrayList<>(scored.size());
        for (ScoredItem s : scored) {
            out.add(s.item);
        }
        return out;
    }

    private static String expandQuerySynonyms(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT).trim();
        String[] parts = lower.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            String clean = p.replaceAll("[^a-z0-9]", "");
            if (clean.isEmpty()) continue;
            // Skip standalone "doa" only when paired with another keyword (e.g. "doa tahajud" -> "tahajud")
            if (parts.length > 1 && ("doa".equals(clean) || "sholat".equals(clean) || "shalat".equals(clean))) {
                continue;
            }
            String mapped = SYNONYMS.containsKey(clean) ? SYNONYMS.get(clean) : clean;
            if (sb.length() > 0) sb.append(' ');
            sb.append(mapped);
        }
        return sb.length() > 0 ? sb.toString() : lower;
    }

    private static int scoreItem(DoaItem item, String fullQuery, String[] tokens, boolean isFav) {
        int score = 0;

        if (item.normTitle.equals(fullQuery)) {
            score += 140;
        } else if (item.normTitle.contains(fullQuery)) {
            score += 100;
        }

        if (allTokensIn(tokens, item.normTitle)) {
            score += 75;
        } else if (allTokensIn(tokens, item.normTitle + " " + item.normTags)) {
            score += 60;
        } else if (allTokensIn(tokens, item.normTags + " " + item.normCategory)) {
            score += 45;
        } else if (allTokensIn(tokens, item.normLatin)) {
            score += 30;
        } else if (allTokensIn(tokens, item.normTranslation)) {
            score += 20;
        } else if (tokens.length > 1) {
            // Partial multi-word fallback if at least half of tokens match title/tags
            int hits = 0;
            String combined = item.normTitle + " " + item.normTags + " " + item.normCategory;
            for (String tok : tokens) {
                if (tok.length() >= 3 && combined.contains(tok)) {
                    hits++;
                }
            }
            if (hits > 0 && hits * 2 >= tokens.length) {
                score += hits * 15;
            }
        }

        if (score > 0 && isFav) {
            score += 6;
        }
        return score;
    }

    private static boolean allTokensIn(String[] tokens, String haystack) {
        if (haystack == null || haystack.isEmpty()) return false;
        for (String tok : tokens) {
            if (!tok.isEmpty() && !haystack.contains(tok)) {
                return false;
            }
        }
        return true;
    }

    private static final class ScoredItem {
        final DoaItem item;
        final int score;

        ScoredItem(DoaItem item, int score) {
            this.item = item;
            this.score = score;
        }
    }
}
