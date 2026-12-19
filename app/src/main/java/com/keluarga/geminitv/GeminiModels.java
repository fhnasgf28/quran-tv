package com.keluarga.geminitv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Unified model catalog supporting both HashMicro Alt (OpenAI Responses API, dynamic syncable via /v1/models)
 * and Google AI Studio Free Tier (Rp 0) Gemini Interactions API v1 models.
 */
public final class GeminiModels {

    public enum Provider {
        HASHMICRO_ALT,
        GEMINI
    }

    public static final String DEFAULT_MODEL_ID = "deepseek-v4.1-flash-hmx";
    public static final String DEFAULT_GEMINI_MODEL_ID = "gemini-4-hydrogen";
    public static final String HASHMICRO_FALLBACK_PRIMARY = "gpt-6-luna";
    public static final String HASHMICRO_FALLBACK_SECONDARY = "deepseek-v4.1-flash-hmx";
    public static final String GEMINI_FALLBACK_MODEL_ID = "gemini-3.5-flash-lite";
    public static final String FALLBACK_MODEL_ID = GEMINI_FALLBACK_MODEL_ID;

    public static final class ModelInfo {
        public final String id;
        public final String label;
        public final String shortLabel;
        public final Provider provider;
        public final boolean supportsThinkingLow;

        public ModelInfo(
                String id,
                String label,
                String shortLabel,
                Provider provider,
                boolean supportsThinkingLow) {
            this.id = id;
            this.label = label;
            this.shortLabel = shortLabel;
            this.provider = provider;
            this.supportsThinkingLow = supportsThinkingLow;
        }
    }

    private static final List<ModelInfo> BUILTIN_HASHMICRO = Collections.unmodifiableList(Arrays.asList(
            new ModelInfo("deepseek-v4.1-flash-hmx", "DeepSeek 4.1 HMX (HashMicro)", "DS 4.1 HMX", Provider.HASHMICRO_ALT, false),
            new ModelInfo("gpt-6-luna", "GPT-6 Luna (HashMicro)", "GPT-6 Luna", Provider.HASHMICRO_ALT, false),
            new ModelInfo("deepseek-v4.1-flash-latest", "DeepSeek 4.1 Latest (HashMicro)", "DS 4.1 Latest", Provider.HASHMICRO_ALT, false),
            new ModelInfo("glm-5.3", "GLM 5.3 (HashMicro)", "GLM 5.3", Provider.HASHMICRO_ALT, false),
            new ModelInfo("muse-wonder-full-1.0", "Muse Wonder 1.0 (HashMicro)", "Muse Wonder", Provider.HASHMICRO_ALT, false)
    ));

    private static final List<ModelInfo> BUILTIN_GEMINI = Collections.unmodifiableList(Arrays.asList(
            new ModelInfo("gemini-4-hydrogen", "Gemini 4 Hydrogen (Gratis)", "4 Hydrogen", Provider.GEMINI, true),
            new ModelInfo("gemini-3.8-flash", "Gemini 3.8 Flash (Gratis)", "3.8 Flash", Provider.GEMINI, true),
            new ModelInfo("gemini-3.6-flash", "Gemini 3.6 Flash (Gratis)", "3.6 Flash", Provider.GEMINI, true),
            new ModelInfo("gemini-3.5-flash-lite", "3.5 Flash-Lite (Cepat)", "3.5 Flash-Lite", Provider.GEMINI, false),
            new ModelInfo("gemini-3.1-flash-lite", "3.1 Flash-Lite (Ringan)", "3.1 Flash-Lite", Provider.GEMINI, false),
            new ModelInfo("gemma-4-31b-it", "Gemma 4 31B (Gratis)", "Gemma 4 31B", Provider.GEMINI, false),
            new ModelInfo("gemma-4-26b-a4b-it", "Gemma 4 26B MoE (Gratis)", "Gemma 4 26B", Provider.GEMINI, false)
    ));

    private static volatile List<String> dynamicHashmicroIds = Collections.emptyList();

    private GeminiModels() {}

    public static void setDynamicHashmicroModelIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            dynamicHashmicroIds = Collections.emptyList();
            return;
        }
        List<String> clean = new ArrayList<>();
        for (String id : ids) {
            if (id != null && !id.trim().isEmpty()) {
                String trimmed = id.trim();
                if (!clean.contains(trimmed)) {
                    clean.add(trimmed);
                }
            }
        }
        dynamicHashmicroIds = Collections.unmodifiableList(clean);
    }

    public static List<String> getDynamicHashmicroModelIds() {
        return dynamicHashmicroIds;
    }

    public static List<ModelInfo> all() {
        Map<String, ModelInfo> map = new LinkedHashMap<>();

        if (!dynamicHashmicroIds.isEmpty()) {
            // Put known fast/top models first if present in dynamic sync, then the rest
            for (ModelInfo preset : BUILTIN_HASHMICRO) {
                if (dynamicHashmicroIds.contains(preset.id)) {
                    map.put(preset.id, preset);
                }
            }
            for (String dynId : dynamicHashmicroIds) {
                if (!map.containsKey(dynId)) {
                    map.put(dynId, makeDynamicHashmicroInfo(dynId));
                }
            }
        } else {
            for (ModelInfo preset : BUILTIN_HASHMICRO) {
                map.put(preset.id, preset);
            }
        }

        for (ModelInfo g : BUILTIN_GEMINI) {
            map.put(g.id, g);
        }
        return Collections.unmodifiableList(new ArrayList<>(map.values()));
    }

    public static List<ModelInfo> allGeminiFreeTier() {
        return BUILTIN_GEMINI;
    }

    public static ModelInfo findById(String id) {
        List<ModelInfo> catalog = all();
        if (id != null && !id.trim().isEmpty()) {
            String trimmed = id.trim();
            for (ModelInfo info : catalog) {
                if (info.id.equals(trimmed)) {
                    return info;
                }
            }
        }
        return catalog.get(0);
    }

    public static ModelInfo cycle(String currentId, int delta) {
        List<ModelInfo> catalog = all();
        int idx = 0;
        for (int i = 0; i < catalog.size(); i++) {
            if (catalog.get(i).id.equals(currentId)) {
                idx = i;
                break;
            }
        }
        int next = (idx + delta) % catalog.size();
        if (next < 0) {
            next += catalog.size();
        }
        return catalog.get(next);
    }

    public static boolean supportsThinkingLow(String modelId) {
        return findById(modelId).supportsThinkingLow;
    }

    public static Provider providerOf(String modelId) {
        return findById(modelId).provider;
    }

    public static String shortLabel(String modelId) {
        return findById(modelId).shortLabel;
    }

    public static String providerBadge(String modelId) {
        return providerOf(modelId) == Provider.HASHMICRO_ALT ? "HashMicro Alt" : "Gratis";
    }

    /**
     * Picks the best alternate model for the 1-click "Coba di <Model>" follow-up chip.
     */
    public static ModelInfo suggestAlternateModel(
            String currentModelId, boolean hasHashmicroKey, boolean hasGeminiKey) {
        if (HASHMICRO_FALLBACK_SECONDARY.equals(currentModelId) && hasHashmicroKey) {
            return findById(HASHMICRO_FALLBACK_PRIMARY); // DS 4.1 HMX -> GPT-6 Luna
        }
        if (HASHMICRO_FALLBACK_PRIMARY.equals(currentModelId)) {
            if (hasGeminiKey) {
                return findById(DEFAULT_GEMINI_MODEL_ID); // GPT-6 Luna -> 4 Hydrogen
            }
            return findById(HASHMICRO_FALLBACK_SECONDARY);
        }
        if (providerOf(currentModelId) == Provider.HASHMICRO_ALT) {
            return findById(HASHMICRO_FALLBACK_PRIMARY);
        }
        // Currently on Gemini model
        if (hasHashmicroKey) {
            return findById(HASHMICRO_FALLBACK_SECONDARY); // Gemini -> DS 4.1 HMX
        }
        return DEFAULT_GEMINI_MODEL_ID.equals(currentModelId)
                ? findById("gemini-3.8-flash")
                : findById(DEFAULT_GEMINI_MODEL_ID);
    }

    public static List<String> parseDynamicModelListJson(String jsonBody) {
        List<String> ids = new ArrayList<>();
        if (jsonBody == null || jsonBody.trim().isEmpty()) {
            return ids;
        }
        try {
            JSONObject root = new JSONObject(jsonBody);
            JSONArray data = root.optJSONArray("data");
            if (data != null) {
                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.optJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    String id = item.optString("id", "").trim();
                    if (!id.isEmpty() && !ids.contains(id)) {
                        ids.add(id);
                    }
                }
            }
            JSONArray combos = root.optJSONArray("combos");
            if (combos != null) {
                for (int i = 0; i < combos.length(); i++) {
                    JSONObject item = combos.optJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    String id = item.optString("id", "").trim();
                    if (!id.isEmpty() && !ids.contains(id)) {
                        ids.add(id);
                    }
                }
            }
        } catch (JSONException ignored) {
            return ids;
        }
        return ids;
    }

    public static String serializeIdList(List<String> ids) {
        JSONArray arr = new JSONArray();
        if (ids != null) {
            for (String id : ids) {
                if (id != null && !id.trim().isEmpty()) {
                    arr.put(id.trim());
                }
            }
        }
        return arr.toString();
    }

    public static List<String> deserializeIdList(String json) {
        List<String> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty() && !out.contains(s)) {
                    out.add(s);
                }
            }
        } catch (JSONException ignored) {
            return out;
        }
        return out;
    }

    private static ModelInfo makeDynamicHashmicroInfo(String id) {
        String shortLbl = id;
        int slash = shortLbl.lastIndexOf('/');
        if (slash >= 0 && slash < shortLbl.length() - 1) {
            shortLbl = shortLbl.substring(slash + 1);
        }
        if (shortLbl.length() > 18) {
            shortLbl = shortLbl.substring(0, 17) + "…";
        }
        return new ModelInfo(id, id + " (HashMicro)", shortLbl, Provider.HASHMICRO_ALT, false);
    }
}
