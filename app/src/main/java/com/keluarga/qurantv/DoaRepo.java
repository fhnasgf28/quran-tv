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
 * 100% Offline repository for 300+ Doa Harian, Shalat Sunnah, Wirid & Tahlil, and Sholawat.
 * Loaded lazily once from assets/doa/doa.json (~300 KB JSON -> ~78 KB compressed in APK).
 */
public final class DoaRepo {
    private static volatile List<DoaSearchLogic.DoaItem> sItems;
    private static volatile List<String> sCategories;

    private DoaRepo() {}

    public static List<DoaSearchLogic.DoaItem> getAll(Context ctx) {
        ensureLoaded(ctx);
        return sItems;
    }

    public static List<String> getCategories(Context ctx) {
        ensureLoaded(ctx);
        return sCategories;
    }

    public static int count(Context ctx) {
        ensureLoaded(ctx);
        return sItems.size();
    }

    public static DoaSearchLogic.DoaItem findById(Context ctx, String id) {
        if (id == null || id.isEmpty()) return null;
        ensureLoaded(ctx);
        for (DoaSearchLogic.DoaItem item : sItems) {
            if (id.equals(item.id)) {
                return item;
            }
        }
        return null;
    }

    public static List<DoaSearchLogic.DoaItem> parseJson(String rawJson) {
        List<DoaSearchLogic.DoaItem> items = new ArrayList<>();
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return items;
        }
        try {
            JSONObject root = new JSONObject(rawJson);
            JSONArray arr = root.optJSONArray("items");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String id = o.optString("id", "doa_" + i);
                    String title = o.optString("title", "");
                    String category = o.optString("category", "Doa Harian");
                    String arabic = o.optString("arabic", "");
                    if (title.isEmpty() || arabic.isEmpty()) continue;
                    List<String> tags = new ArrayList<>();
                    JSONArray tagArr = o.optJSONArray("tags");
                    if (tagArr != null) {
                        for (int j = 0; j < tagArr.length(); j++) {
                            String t = tagArr.optString(j, "").trim();
                            if (!t.isEmpty()) tags.add(t);
                        }
                    }
                    items.add(new DoaSearchLogic.DoaItem(
                            id,
                            title,
                            category,
                            arabic,
                            o.optString("latin", ""),
                            o.optString("translation", ""),
                            o.optString("source", ""),
                            tags
                    ));
                }
            }
        } catch (Exception ignored) {
        }
        return items;
    }

    private static synchronized void ensureLoaded(Context ctx) {
        if (sItems != null && sCategories != null) {
            return;
        }
        List<DoaSearchLogic.DoaItem> loadedItems = new ArrayList<>();
        List<String> loadedCats = new ArrayList<>();
        try (InputStream is = ctx.getApplicationContext().getAssets().open("doa/doa.json")) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) {
                baos.write(buf, 0, n);
            }
            String raw = new String(baos.toByteArray(), StandardCharsets.UTF_8);
            JSONObject root = new JSONObject(raw);
            JSONArray cats = root.optJSONArray("categories");
            if (cats != null) {
                for (int i = 0; i < cats.length(); i++) {
                    String c = cats.optString(i, "").trim();
                    if (!c.isEmpty()) loadedCats.add(c);
                }
            }
            loadedItems = parseJson(raw);
        } catch (Exception ignored) {
        }
        sItems = Collections.unmodifiableList(loadedItems);
        sCategories = Collections.unmodifiableList(loadedCats);
    }
}
