package com.keluarga.geminitv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure-Java protocol helper for the Gemini Interactions API v1
 * (POST https://generativelanguage.googleapis.com/v1/interactions)
 * plus shared TV system instructions & display/TTS formatting.
 */
public final class GeminiProtocol {

    public static final String INTERACTIONS_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1/interactions";
    public static final String INTERACTIONS_STREAM_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1/interactions?alt=sse";
    public static final String MODELS_TEST_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models?pageSize=5";

    public static final String STYLE_CONCISE = "concise";
    public static final String STYLE_DETAILED = "detailed";
    public static final String STYLE_DEEP = "deep";

    // Free Tier retains interactions server-side for 24 hours; keep a safe 20-hour margin.
    public static final long INTERACTION_TTL_MS = 20L * 60L * 60L * 1000L;

    private static final Pattern MD_HEADING = Pattern.compile("(?m)^\\s{0,3}#{1,6}\\s+");
    private static final Pattern MD_HR = Pattern.compile("(?m)^\\s*[-*_]{3,}\\s*$");
    private static final Pattern MD_BOLD_ITALIC = Pattern.compile("\\*\\*\\*(.+?)\\*\\*\\*");
    private static final Pattern MD_BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern MD_ITALIC = Pattern.compile("(?<![\\w*])\\*([^\\s*][^*]*?)\\*(?![\\w*])");
    private static final Pattern MD_CODE = Pattern.compile("`([^`]+)`");
    private static final Pattern MD_BULLET = Pattern.compile("(?m)^\\s*[\\*\\-]\\s+");
    private static final Pattern MULTI_NEWLINE = Pattern.compile("\\n{3,}");

    public static final class ParsedInteraction {
        public final String interactionId;
        public final String status;
        public final String rawText;
        public final String displayText;
        public final List<OpenAiResponsesProtocol.FunctionCall> functionCalls;

        public ParsedInteraction(String interactionId, String status, String rawText, String displayText) {
            this(interactionId, status, rawText, displayText, Collections.emptyList());
        }

        public ParsedInteraction(
                String interactionId,
                String status,
                String rawText,
                String displayText,
                List<OpenAiResponsesProtocol.FunctionCall> functionCalls) {
            this.interactionId = interactionId;
            this.status = status;
            this.rawText = rawText;
            this.displayText = displayText;
            this.functionCalls = functionCalls == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(functionCalls);
        }
    }

    public static final class ParsedError {
        public final int httpCode;
        public final String apiCode;
        public final String rawMessage;
        public final String userMessage;
        public final boolean retryableWithFallback;
        public final boolean staleInteractionError;

        public ParsedError(
                int httpCode,
                String apiCode,
                String rawMessage,
                String userMessage,
                boolean retryableWithFallback,
                boolean staleInteractionError) {
            this.httpCode = httpCode;
            this.apiCode = apiCode;
            this.rawMessage = rawMessage;
            this.userMessage = userMessage;
            this.retryableWithFallback = retryableWithFallback;
            this.staleInteractionError = staleInteractionError;
        }
    }

    private GeminiProtocol() {}

    public static String buildSystemInstruction(String answerStyle) {
        if (STYLE_DEEP.equals(answerStyle)) {
            return "Kamu adalah asisten pintar keluarga di layar TV 43 inci. "
                    + "Jawab dalam bahasa Indonesia yang sangat cerdas, lengkap, mendalam, namun tetap hangat dan mudah dibaca dari jarak 3 meter. "
                    + "Uraikan penjelasan secara terstruktur dengan paragraf singkat dan poin bernomor 1, 2, 3, serta sertakan contoh atau catatan praktis yang bermanfaat. "
                    + "Jangan gunakan simbol markdown bintang ganda, pagar judul, atau tabel rumit karena jawaban akan dibaca di TV dan dibacakan suara.";
        }
        if (STYLE_CONCISE.equals(answerStyle)) {
            return "Kamu adalah asisten keluarga yang hangat, sopan, dan ramah orang tua di layar TV 43 inci. "
                    + "Jawab dalam bahasa Indonesia yang sangat jelas, singkat, dan langsung ke inti (maksimal 4 sampai 6 baris atau 3 poin bernomor). "
                    + "Jangan gunakan simbol markdown seperti tanda bintang ganda, pagar judul, atau tabel rumit karena jawaban akan dibaca di TV dan dibacakan suara.";
        }
        // Default: STYLE_DETAILED (longer, smarter, well-structured living-room TV answers)
        return "Kamu adalah asisten pintar keluarga yang hangat, cerdas, dan jelas di layar TV 43 inci. "
                + "Jawab dalam bahasa Indonesia yang lengkap, runtut, dan mudah dipahami dari jarak 3 meter (sekitar 2 sampai 4 paragraf atau 4 sampai 6 poin bernomor yang jelas beserta penjelasan singkatnya). "
                + "Jangan gunakan simbol markdown bintang ganda, pagar judul, atau tabel rumit karena jawaban akan tampil di TV dan dibacakan dengan suara.";
    }

    public static JSONObject buildCreateInteractionPayload(
            String modelId,
            String userInput,
            String answerStyle,
            String previousInteractionId) throws JSONException {
        return buildCreateInteractionPayload(modelId, userInput, answerStyle, previousInteractionId, null);
    }

    public static JSONObject buildCreateInteractionPayload(
            String modelId,
            String userInput,
            String answerStyle,
            String previousInteractionId,
            List<McpClient.ToolDef> mcpTools) throws JSONException {
        return buildCreateInteractionPayload(modelId, userInput, answerStyle, previousInteractionId, mcpTools, false);
    }

    public static JSONObject buildCreateInteractionPayload(
            String modelId,
            String userInput,
            String answerStyle,
            String previousInteractionId,
            List<McpClient.ToolDef> mcpTools,
            boolean stream) throws JSONException {
        JSONObject payload = new JSONObject();
        payload.put("model", modelId);
        payload.put("input", userInput);
        payload.put("system_instruction", buildSystemInstruction(answerStyle));
        if (stream) {
            payload.put("stream", true);
        }

        if (previousInteractionId != null && !previousInteractionId.trim().isEmpty()) {
            payload.put("previous_interaction_id", previousInteractionId.trim());
        }

        int maxTokens;
        if (STYLE_DEEP.equals(answerStyle)) {
            maxTokens = 2200;
        } else if (STYLE_DETAILED.equals(answerStyle)) {
            maxTokens = 1400;
        } else {
            maxTokens = 650;
        }

        JSONObject genConfig = new JSONObject();
        genConfig.put("max_output_tokens", maxTokens);
        if (GeminiModels.supportsThinkingLow(modelId)) {
            genConfig.put("thinking_level", "low");
        }
        payload.put("generation_config", genConfig);

        if (mcpTools != null && !mcpTools.isEmpty()) {
            JSONArray toolsArr = new JSONArray();
            for (McpClient.ToolDef t : mcpTools) {
                JSONObject fn = new JSONObject();
                fn.put("type", "function");
                fn.put("name", t.name);
                fn.put("description", t.description.isEmpty() ? ("MCP server tool: " + t.name) : t.description);
                fn.put("parameters", t.inputSchema);
                toolsArr.put(fn);
            }
            payload.put("tools", toolsArr);
        }
        return payload;
    }

    public static boolean canReusePreviousInteraction(
            String previousInteractionId,
            String previousModelId,
            String currentModelId,
            long lastUpdatedAtMs,
            long nowMs) {
        if (previousInteractionId == null || previousInteractionId.trim().isEmpty()) {
            return false;
        }
        if (previousModelId == null || !previousModelId.equals(currentModelId)) {
            return false;
        }
        if (lastUpdatedAtMs <= 0 || nowMs < lastUpdatedAtMs) {
            return false;
        }
        return (nowMs - lastUpdatedAtMs) < INTERACTION_TTL_MS;
    }

    public static ParsedInteraction parseInteractionResponse(String jsonBody) throws JSONException {
        JSONObject root = new JSONObject(jsonBody);
        String id = root.optString("id", "");
        String status = root.optString("status", "");
        StringBuilder combined = new StringBuilder();
        List<OpenAiResponsesProtocol.FunctionCall> calls = new ArrayList<>();

        JSONArray steps = root.optJSONArray("steps");
        if (steps != null) {
            for (int i = 0; i < steps.length(); i++) {
                JSONObject step = steps.optJSONObject(i);
                if (step != null && "function_call".equals(step.optString("type"))) {
                    String callId = step.optString("id", "");
                    String name = step.optString("name", "").trim();
                    JSONObject args = OpenAiResponsesProtocol.parseArguments(step.opt("arguments"));
                    if (!name.isEmpty()) {
                        calls.add(new OpenAiResponsesProtocol.FunctionCall(callId, name, args));
                    }
                }
            }
            int lastModelStart = -1;
            for (int i = steps.length() - 1; i >= 0; i--) {
                JSONObject step = steps.optJSONObject(i);
                if (step != null && "model_output".equals(step.optString("type"))) {
                    lastModelStart = i;
                } else if (lastModelStart != -1) {
                    break;
                }
            }
            if (lastModelStart != -1) {
                for (int i = lastModelStart; i < steps.length(); i++) {
                    JSONObject step = steps.optJSONObject(i);
                    if (step == null || !"model_output".equals(step.optString("type"))) {
                        continue;
                    }
                    JSONArray content = step.optJSONArray("content");
                    if (content == null) {
                        continue;
                    }
                    for (int j = 0; j < content.length(); j++) {
                        JSONObject item = content.optJSONObject(j);
                        if (item != null && "text".equals(item.optString("type"))) {
                            String text = item.optString("text", "");
                            if (!text.isEmpty()) {
                                if (combined.length() > 0) {
                                    combined.append("\n");
                                }
                                combined.append(text);
                            }
                        }
                    }
                }
            }
        }

        String raw = combined.toString().trim();
        String display = cleanForTvDisplay(raw);
        return new ParsedInteraction(id, status, raw, display, calls);
    }

    public static ParsedError parseApiError(int httpCode, String responseBody) {
        String apiCode = "";
        String rawMsg = "";
        if (responseBody != null && !responseBody.trim().isEmpty()) {
            try {
                JSONObject root = new JSONObject(responseBody);
                JSONObject err = root.optJSONObject("error");
                if (err != null) {
                    apiCode = err.optString("code", err.optString("status", ""));
                    rawMsg = err.optString("message", "");
                }
            } catch (JSONException ignored) {
                rawMsg = responseBody.trim();
            }
        }

        String lower = (apiCode + " " + rawMsg).toLowerCase(Locale.US);
        boolean staleInteraction = (httpCode == 400 || httpCode == 404)
                && (lower.contains("previous_interaction_id") || (lower.contains("interaction") && lower.contains("not found")));

        boolean retryableFallback = httpCode == 503
                || httpCode == 500
                || httpCode == 502
                || httpCode == 504
                || httpCode == 429
                || lower.contains("service_unavailable")
                || lower.contains("high demand")
                || lower.contains("overloaded");

        String userMsg;
        if (httpCode == 401 || httpCode == 403 || lower.contains("api key") || lower.contains("permission")) {
            userMsg = "Kunci API Gemini belum valid atau ditolak server. Periksa di menu Pengaturan.";
        } else if (httpCode == 429 || lower.contains("quota") || lower.contains("rate")) {
            userMsg = "Kuota gratis untuk model ini sedang penuh. Coba lagi sebentar atau ganti model di Pengaturan.";
        } else if (httpCode == 503 || lower.contains("high demand") || lower.contains("service_unavailable")) {
            userMsg = "Server model Gemini sedang ramai. Coba ulangi atau aktifkan Auto-Fallback di Pengaturan.";
        } else if (httpCode == 400) {
            userMsg = "Permintaan tidak diterima server (" + (rawMsg.isEmpty() ? "400" : trimLen(rawMsg, 90)) + ").";
        } else {
            userMsg = "Gagal terhubung ke Gemini (HTTP " + httpCode + "). Periksa koneksi Wi-Fi TV.";
        }

        return new ParsedError(httpCode, apiCode, rawMsg, userMsg, retryableFallback, staleInteraction);
    }

    public static String cleanForTvDisplay(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "";
        }
        String s = raw.replace("\r\n", "\n").replace("\r", "\n");
        s = MD_HR.matcher(s).replaceAll("");
        s = MD_HEADING.matcher(s).replaceAll("");
        s = MD_BOLD_ITALIC.matcher(s).replaceAll("$1");
        s = MD_BOLD.matcher(s).replaceAll("$1");
        s = MD_ITALIC.matcher(s).replaceAll("$1");
        s = MD_CODE.matcher(s).replaceAll("$1");
        s = MD_BULLET.matcher(s).replaceAll("• ");
        s = MULTI_NEWLINE.matcher(s).replaceAll("\n\n");
        return s.trim();
    }

    public static String cleanForTts(String displayText) {
        if (displayText == null || displayText.trim().isEmpty()) {
            return "";
        }
        String s = cleanForTvDisplay(displayText);
        s = s.replace("• ", "");
        s = s.replace("\n\n", ". ");
        s = s.replace("\n", ". ");
        s = s.replace("..", ".");
        return s.trim();
    }

    private static String trimLen(String s, int max) {
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, max - 3) + "...";
    }
}
