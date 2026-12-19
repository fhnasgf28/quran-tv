package com.keluarga.geminitv;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Private SharedPreferences store for Gemini TV settings, local quota guard,
 * dynamic HashMicro Alt model cache, and both private API keys (Google Gemini & HashMicro Alt).
 */
public final class AppPrefs {

    private static final String PREF_NAME = "gemini_tv_prefs";
    private static final String KEY_API_KEY = "api_key";
    private static final String KEY_HASHMICRO_API_KEY = "hashmicro_api_key";
    private static final String KEY_HASHMICRO_BASE_URL = "hashmicro_base_url";
    private static final String KEY_HASHMICRO_MODELS_JSON = "hashmicro_models_json";
    private static final String KEY_MODEL_ID = "model_id";
    private static final String KEY_AUTO_FALLBACK = "auto_fallback";
    private static final String KEY_TTS_ENABLED = "tts_enabled";
    private static final String KEY_TTS_RATE = "tts_rate";
    private static final String KEY_ANSWER_STYLE = "answer_style";
    private static final String KEY_LOCAL_ACTIONS = "local_actions";
    private static final String KEY_DAILY_LIMIT = "daily_limit";
    private static final String KEY_DAILY_USED = "daily_used";
    private static final String KEY_DAILY_DATE = "daily_date";
    private static final String KEY_HISTORY_LIMIT = "history_limit";
    private static final String KEY_SHORTCUT_LABEL = "shortcut_label";
    private static final String KEY_MCP_URL = "mcp_url";
    private static final String KEY_MCP_TOKEN = "mcp_token";
    private static final String KEY_MCP_ENABLED = "mcp_enabled";
    private static final String KEY_MCP_CONFIRM_MODE = "mcp_confirm_mode";

    public static final String MCP_CONFIRM_WRITE_ONLY = "write_only";
    public static final String MCP_CONFIRM_ALWAYS = "always";
    public static final String MCP_CONFIRM_AUTO = "auto";
    public static final String[] MCP_CONFIRM_OPTIONS = new String[] {
            MCP_CONFIRM_WRITE_ONLY, MCP_CONFIRM_ALWAYS, MCP_CONFIRM_AUTO
    };

    public static final String IMPORT_DROP_FILENAME = "import_key.txt";

    public static final int[] DAILY_LIMIT_OPTIONS = new int[] { 25, 50, 100, 0 };
    public static final int[] HISTORY_LIMIT_OPTIONS = new int[] { 5, 10, 20, 0 };
    public static final float[] TTS_RATE_OPTIONS = new float[] { 0.85f, 1.0f, 1.15f };
    public static final String[] ANSWER_STYLE_OPTIONS = new String[] {
            GeminiProtocol.STYLE_CONCISE,
            GeminiProtocol.STYLE_DETAILED,
            GeminiProtocol.STYLE_DEEP
    };

    private final SharedPreferences prefs;

    public AppPrefs(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        restoreDynamicHashmicroModels();
    }

    public void restoreDynamicHashmicroModels() {
        String saved = prefs.getString(KEY_HASHMICRO_MODELS_JSON, "");
        if (!saved.isEmpty()) {
            GeminiModels.setDynamicHashmicroModelIds(GeminiModels.deserializeIdList(saved));
        }
    }

    public void saveDynamicHashmicroModels(List<String> modelIds) {
        GeminiModels.setDynamicHashmicroModelIds(modelIds);
        prefs.edit().putString(KEY_HASHMICRO_MODELS_JSON, GeminiModels.serializeIdList(modelIds)).apply();
    }

    public String getApiKey() {
        return prefs.getString(KEY_API_KEY, "").trim();
    }

    public void setApiKey(String key) {
        prefs.edit().putString(KEY_API_KEY, key == null ? "" : key.trim()).apply();
    }

    public boolean hasApiKey() {
        return getApiKey().length() >= 16;
    }

    public String getHashmicroApiKey() {
        return prefs.getString(KEY_HASHMICRO_API_KEY, "").trim();
    }

    public void setHashmicroApiKey(String key) {
        prefs.edit().putString(KEY_HASHMICRO_API_KEY, key == null ? "" : key.trim()).apply();
    }

    public boolean hasHashmicroApiKey() {
        return getHashmicroApiKey().length() >= 12;
    }

    public String getHashmicroBaseUrl() {
        return OpenAiResponsesProtocol.normalizeBaseUrl(
                prefs.getString(KEY_HASHMICRO_BASE_URL, OpenAiResponsesProtocol.DEFAULT_BASE_URL));
    }

    public void setHashmicroBaseUrl(String baseUrl) {
        prefs.edit().putString(KEY_HASHMICRO_BASE_URL,
                OpenAiResponsesProtocol.normalizeBaseUrl(baseUrl)).apply();
    }

    public boolean hasActiveKeyForModel(String modelId) {
        if (GeminiModels.providerOf(modelId) == GeminiModels.Provider.HASHMICRO_ALT) {
            return hasHashmicroApiKey();
        }
        return hasApiKey();
    }

    public boolean hasAnyApiKey() {
        return hasHashmicroApiKey() || hasApiKey();
    }

    public String getModelId() {
        String fallbackDefault = hasHashmicroApiKey()
                ? GeminiModels.DEFAULT_MODEL_ID
                : GeminiModels.DEFAULT_GEMINI_MODEL_ID;
        String id = prefs.getString(KEY_MODEL_ID, fallbackDefault);
        return GeminiModels.findById(id).id;
    }

    public void setModelId(String modelId) {
        prefs.edit().putString(KEY_MODEL_ID, GeminiModels.findById(modelId).id).apply();
    }

    public boolean isAutoFallbackEnabled() {
        return prefs.getBoolean(KEY_AUTO_FALLBACK, true);
    }

    public void setAutoFallbackEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_FALLBACK, enabled).apply();
    }

    public boolean isTtsEnabled() {
        return prefs.getBoolean(KEY_TTS_ENABLED, true);
    }

    public void setTtsEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_TTS_ENABLED, enabled).apply();
    }

    public float getTtsRate() {
        return prefs.getFloat(KEY_TTS_RATE, 1.0f);
    }

    public void setTtsRate(float rate) {
        prefs.edit().putFloat(KEY_TTS_RATE, rate).apply();
    }

    public float cycleTtsRate(int delta) {
        float current = getTtsRate();
        int idx = 1;
        for (int i = 0; i < TTS_RATE_OPTIONS.length; i++) {
            if (Math.abs(TTS_RATE_OPTIONS[i] - current) < 0.05f) {
                idx = i;
                break;
            }
        }
        int next = (idx + delta) % TTS_RATE_OPTIONS.length;
        if (next < 0) {
            next += TTS_RATE_OPTIONS.length;
        }
        float val = TTS_RATE_OPTIONS[next];
        setTtsRate(val);
        return val;
    }

    public static String formatTtsRateLabel(float rate) {
        if (rate < 0.92f) {
            return "Pelan 0.85x";
        }
        if (rate > 1.08f) {
            return "Cepat 1.15x";
        }
        return "Normal 1.0x";
    }

    public String getAnswerStyle() {
        String s = prefs.getString(KEY_ANSWER_STYLE, GeminiProtocol.STYLE_DETAILED);
        if (GeminiProtocol.STYLE_CONCISE.equals(s) || GeminiProtocol.STYLE_DEEP.equals(s)) {
            return s;
        }
        return GeminiProtocol.STYLE_DETAILED;
    }

    public void setAnswerStyle(String style) {
        prefs.edit().putString(KEY_ANSWER_STYLE, style).apply();
    }

    public String cycleAnswerStyle(int delta) {
        String cur = getAnswerStyle();
        int idx = 1;
        for (int i = 0; i < ANSWER_STYLE_OPTIONS.length; i++) {
            if (ANSWER_STYLE_OPTIONS[i].equals(cur)) {
                idx = i;
                break;
            }
        }
        int next = (idx + delta) % ANSWER_STYLE_OPTIONS.length;
        if (next < 0) {
            next += ANSWER_STYLE_OPTIONS.length;
        }
        String chosen = ANSWER_STYLE_OPTIONS[next];
        setAnswerStyle(chosen);
        return chosen;
    }

    public static String formatAnswerStyleLabel(String style) {
        if (GeminiProtocol.STYLE_DEEP.equals(style)) {
            return "Sangat mendalam";
        }
        if (GeminiProtocol.STYLE_CONCISE.equals(style)) {
            return "Ringkas & cepat";
        }
        return "Lengkap & jelas";
    }

    public boolean isLocalActionsEnabled() {
        return prefs.getBoolean(KEY_LOCAL_ACTIONS, true);
    }

    public void setLocalActionsEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_LOCAL_ACTIONS, enabled).apply();
    }

    public int getDailyLimit() {
        return prefs.getInt(KEY_DAILY_LIMIT, 50);
    }

    public void setDailyLimit(int limit) {
        prefs.edit().putInt(KEY_DAILY_LIMIT, Math.max(0, limit)).apply();
    }

    public int cycleDailyLimit(int delta) {
        int next = cycleIntOption(DAILY_LIMIT_OPTIONS, getDailyLimit(), delta);
        setDailyLimit(next);
        return next;
    }

    public static String formatDailyLimitLabel(int limit) {
        return limit <= 0 ? "Tanpa batas lokal" : (limit + " tanya / hari");
    }

    public int getHistoryLimit() {
        return prefs.getInt(KEY_HISTORY_LIMIT, ChatHistoryStore.DEFAULT_MAX_CHATS);
    }

    public void setHistoryLimit(int limit) {
        prefs.edit().putInt(KEY_HISTORY_LIMIT, Math.max(0, limit)).apply();
    }

    public int cycleHistoryLimit(int delta) {
        int next = cycleIntOption(HISTORY_LIMIT_OPTIONS, getHistoryLimit(), delta);
        setHistoryLimit(next);
        return next;
    }

    public static String formatHistoryLimitLabel(int limit) {
        return limit <= 0 ? "Mati (0 KB)" : ("Maks. " + limit + " obrolan");
    }

    public String getShortcutLabel() {
        return prefs.getString(KEY_SHORTCUT_LABEL, "Xiaomi TV+");
    }

    public void setShortcutLabel(String label) {
        prefs.edit().putString(KEY_SHORTCUT_LABEL, label == null ? "Xiaomi TV+" : label).apply();
    }

    public String getMcpUrl() {
        return McpClient.normalizeUrl(prefs.getString(KEY_MCP_URL, ""));
    }

    public void setMcpUrl(String url) {
        prefs.edit().putString(KEY_MCP_URL, McpClient.normalizeUrl(url)).apply();
    }

    public String getMcpToken() {
        return prefs.getString(KEY_MCP_TOKEN, "").trim();
    }

    public void setMcpToken(String token) {
        prefs.edit().putString(KEY_MCP_TOKEN, token == null ? "" : token.trim()).apply();
    }

    public boolean isMcpEnabled() {
        return prefs.getBoolean(KEY_MCP_ENABLED, true) && McpClient.isValidEndpointUrl(getMcpUrl());
    }

    public boolean isMcpToggleOn() {
        return prefs.getBoolean(KEY_MCP_ENABLED, true);
    }

    public void setMcpEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_MCP_ENABLED, enabled).apply();
    }

    public String getMcpConfirmMode() {
        String s = prefs.getString(KEY_MCP_CONFIRM_MODE, MCP_CONFIRM_WRITE_ONLY);
        if (MCP_CONFIRM_ALWAYS.equals(s) || MCP_CONFIRM_AUTO.equals(s)) {
            return s;
        }
        return MCP_CONFIRM_WRITE_ONLY;
    }

    public void setMcpConfirmMode(String mode) {
        prefs.edit().putString(KEY_MCP_CONFIRM_MODE, mode).apply();
    }

    public String cycleMcpConfirmMode(int delta) {
        String cur = getMcpConfirmMode();
        int idx = 0;
        for (int i = 0; i < MCP_CONFIRM_OPTIONS.length; i++) {
            if (MCP_CONFIRM_OPTIONS[i].equals(cur)) {
                idx = i;
                break;
            }
        }
        int next = (idx + delta) % MCP_CONFIRM_OPTIONS.length;
        if (next < 0) {
            next += MCP_CONFIRM_OPTIONS.length;
        }
        String chosen = MCP_CONFIRM_OPTIONS[next];
        setMcpConfirmMode(chosen);
        return chosen;
    }

    public static String formatMcpConfirmLabel(String mode) {
        if (MCP_CONFIRM_ALWAYS.equals(mode)) {
            return "Selalu tanya";
        }
        if (MCP_CONFIRM_AUTO.equals(mode)) {
            return "Otomatis";
        }
        return "Aksi tulis saja";
    }

    public static String formatShortMcpUrl(String url) {
        String clean = McpClient.normalizeUrl(url);
        if (clean.isEmpty()) {
            return "Belum diatur";
        }
        String noScheme = clean.replaceFirst("^https?://", "");
        if (noScheme.length() <= 24) {
            return noScheme;
        }
        return noScheme.substring(0, 23) + "…";
    }

    public int getDailyUsedCount() {
        String today = todayKey();
        String savedDate = prefs.getString(KEY_DAILY_DATE, "");
        if (!today.equals(savedDate)) {
            prefs.edit().putString(KEY_DAILY_DATE, today).putInt(KEY_DAILY_USED, 0).apply();
            return 0;
        }
        return prefs.getInt(KEY_DAILY_USED, 0);
    }

    public boolean isDailyLimitReached() {
        int limit = getDailyLimit();
        return limit > 0 && getDailyUsedCount() >= limit;
    }

    public int incrementDailyUsed() {
        int next = getDailyUsedCount() + 1;
        prefs.edit().putString(KEY_DAILY_DATE, todayKey()).putInt(KEY_DAILY_USED, next).apply();
        return next;
    }

    public String formatQuotaRatio() {
        int used = getDailyUsedCount();
        int limit = getDailyLimit();
        if (limit <= 0) {
            return used + " / ∞";
        }
        return used + " / " + limit;
    }

    public String formatFooterQuota() {
        int used = getDailyUsedCount();
        int limit = getDailyLimit();
        if (limit <= 0) {
            return used + " tanya hari ini  ·  0 MB idle";
        }
        return used + " / " + limit + " hari ini  ·  0 MB idle";
    }

    /**
     * One-shot private import from /sdcard/Android/data/com.keluarga.geminitv/files/import_key.txt.
     * Supports either:
     *  - key=value lines (gemini=..., hashmicro=..., hashmicro_url=..., default_model=..., answer_style=...)
     *  - single raw key line (sk-... auto-routes to HashMicro Alt; AQ.../AIza... routes to Gemini)
     * Always deletes the drop file immediately after reading.
     */
    public boolean tryImportKeyFromDropFile(Context context) {
        File dir = context.getExternalFilesDir(null);
        if (dir == null) {
            return false;
        }
        File drop = new File(dir, IMPORT_DROP_FILENAME);
        if (!drop.exists() || !drop.isFile()) {
            return false;
        }
        String text = readFullText(drop);
        //noinspection ResultOfMethodCallIgnored
        drop.delete();
        if (text == null || text.trim().isEmpty()) {
            return false;
        }
        boolean importedAny = false;
        for (String rawLine : text.split("\\r?\\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int eq = line.indexOf('=');
            if (eq > 0) {
                String k = line.substring(0, eq).trim().toLowerCase(Locale.US);
                String v = line.substring(eq + 1).trim();
                if (v.isEmpty()) {
                    continue;
                }
                if ("gemini".equals(k) && v.length() >= 16) {
                    setApiKey(v);
                    importedAny = true;
                } else if ("hashmicro".equals(k) && v.length() >= 12) {
                    setHashmicroApiKey(v);
                    importedAny = true;
                } else if ("hashmicro_url".equals(k)) {
                    setHashmicroBaseUrl(v);
                    importedAny = true;
                } else if ("default_model".equals(k)) {
                    setModelId(v);
                    importedAny = true;
                } else if ("answer_style".equals(k)) {
                    setAnswerStyle(v);
                    importedAny = true;
                } else if ("mcp_url".equals(k)) {
                    setMcpUrl(v);
                    importedAny = true;
                } else if ("mcp_token".equals(k)) {
                    setMcpToken(v);
                    importedAny = true;
                } else if ("mcp_enabled".equals(k)) {
                    setMcpEnabled("true".equalsIgnoreCase(v) || "1".equals(v));
                    importedAny = true;
                }
            } else if (line.startsWith("sk-") && line.length() >= 12) {
                setHashmicroApiKey(line);
                importedAny = true;
            } else if (line.length() >= 16) {
                setApiKey(line);
                importedAny = true;
            }
        }
        return importedAny;
    }

    public static String maskApiKey(String key) {
        if (key == null) {
            return "Belum diatur";
        }
        String k = key.trim();
        if (k.isEmpty()) {
            return "Belum diatur";
        }
        if (k.length() <= 10) {
            return "••••••••••";
        }
        String head = k.substring(0, 6);
        String tail = k.substring(k.length() - 4);
        return head + "••••••••••••••" + tail;
    }

    private static int cycleIntOption(int[] options, int current, int delta) {
        int idx = 0;
        for (int i = 0; i < options.length; i++) {
            if (options[i] == current) {
                idx = i;
                break;
            }
        }
        int next = (idx + delta) % options.length;
        if (next < 0) {
            next += options.length;
        }
        return options[next];
    }

    private static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static String readFullText(File file) {
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buf = new byte[(int) Math.min(file.length(), 8192)];
            int read = 0;
            while (read < buf.length) {
                int n = fis.read(buf, read, buf.length - read);
                if (n <= 0) {
                    break;
                }
                read += n;
            }
            return new String(buf, 0, read, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return null;
        }
    }
}
