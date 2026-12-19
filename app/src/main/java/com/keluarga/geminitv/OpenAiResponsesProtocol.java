package com.keluarga.geminitv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java protocol helper for OpenAI Responses API gateways
 * (e.g., HashMicro Alt at https://xai.hashmicro.co/v1/responses and /v1/models),
 * including function-calling tools for Remote MCP servers.
 */
public final class OpenAiResponsesProtocol {

    public static final String DEFAULT_BASE_URL = "https://xai.hashmicro.co/v1";

    public static final class FunctionCall {
        public final String callId;
        public final String name;
        public final JSONObject arguments;

        public FunctionCall(String callId, String name, JSONObject arguments) {
            this.callId = callId == null ? "" : callId;
            this.name = name == null ? "" : name;
            this.arguments = arguments != null ? arguments : new JSONObject();
        }
    }

    public static final class ParsedResponse {
        public final String responseId;
        public final String status;
        public final String resolvedModel;
        public final String rawText;
        public final String displayText;
        public final List<FunctionCall> functionCalls;

        public ParsedResponse(
                String responseId,
                String status,
                String resolvedModel,
                String rawText,
                String displayText,
                List<FunctionCall> functionCalls) {
            this.responseId = responseId;
            this.status = status;
            this.resolvedModel = resolvedModel;
            this.rawText = rawText;
            this.displayText = displayText;
            this.functionCalls = functionCalls == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(functionCalls);
        }
    }

    private OpenAiResponsesProtocol() {}

    public static String responsesEndpoint(String baseUrl) {
        return normalizeBaseUrl(baseUrl) + "/responses";
    }

    public static String modelsEndpoint(String baseUrl) {
        return normalizeBaseUrl(baseUrl) + "/models";
    }

    public static String normalizeBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            return DEFAULT_BASE_URL;
        }
        String s = baseUrl.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s.isEmpty() ? DEFAULT_BASE_URL : s;
    }

    public static JSONObject buildCreateResponsePayload(
            String modelId,
            String userInput,
            String answerStyle) throws JSONException {
        return buildCreateResponsePayload(modelId, userInput, answerStyle, null);
    }

    public static JSONObject buildCreateResponsePayload(
            String modelId,
            String userInput,
            String answerStyle,
            List<McpClient.ToolDef> mcpTools) throws JSONException {
        return buildCreateResponsePayload(modelId, userInput, answerStyle, mcpTools, false);
    }

    public static JSONObject buildCreateResponsePayload(
            String modelId,
            String userInput,
            String answerStyle,
            List<McpClient.ToolDef> mcpTools,
            boolean stream) throws JSONException {
        JSONObject payload = new JSONObject();
        payload.put("model", modelId);
        payload.put("instructions", GeminiProtocol.buildSystemInstruction(answerStyle));
        payload.put("input", userInput);
        if (stream) {
            payload.put("stream", true);
        }

        int maxTokens;
        if (GeminiProtocol.STYLE_DEEP.equals(answerStyle)) {
            maxTokens = 2800;
        } else if (GeminiProtocol.STYLE_DETAILED.equals(answerStyle)) {
            maxTokens = 1800;
        } else {
            maxTokens = 950;
        }
        payload.put("max_output_tokens", maxTokens);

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

    public static ParsedResponse parseResponse(String jsonBody) throws JSONException {
        JSONObject root = new JSONObject(jsonBody);
        String id = root.optString("id", "");
        String status = root.optString("status", "");
        String resolvedModel = root.optString("model", "");

        List<FunctionCall> calls = new ArrayList<>();
        String raw = root.optString("output_text", "").trim();
        StringBuilder sb = new StringBuilder();

        JSONArray output = root.optJSONArray("output");
        if (output != null) {
            for (int i = 0; i < output.length(); i++) {
                JSONObject item = output.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String type = item.optString("type", "");
                if ("function_call".equals(type)) {
                    String callId = item.optString("call_id", item.optString("id", ""));
                    String name = item.optString("name", "").trim();
                    JSONObject args = parseArguments(item.opt("arguments"));
                    if (!name.isEmpty()) {
                        calls.add(new FunctionCall(callId, name, args));
                    }
                } else if ("message".equals(type) && raw.isEmpty()) {
                    JSONArray content = item.optJSONArray("content");
                    if (content == null) {
                        continue;
                    }
                    for (int j = 0; j < content.length(); j++) {
                        JSONObject part = content.optJSONObject(j);
                        if (part == null) {
                            continue;
                        }
                        String pType = part.optString("type", "");
                        if ("output_text".equals(pType) || "text".equals(pType)) {
                            String txt = part.optString("text", "");
                            if (!txt.isEmpty()) {
                                if (sb.length() > 0) {
                                    sb.append("\n");
                                }
                                sb.append(txt);
                            }
                        }
                    }
                }
            }
        }
        if (raw.isEmpty()) {
            raw = sb.toString().trim();
        }

        String display = GeminiProtocol.cleanForTvDisplay(raw);
        return new ParsedResponse(id, status, resolvedModel, raw, display, calls);
    }

    public static JSONObject parseArguments(Object rawArgs) {
        if (rawArgs instanceof JSONObject) {
            return (JSONObject) rawArgs;
        }
        if (rawArgs instanceof String) {
            String s = ((String) rawArgs).trim();
            if (s.startsWith("{")) {
                try {
                    return new JSONObject(s);
                } catch (JSONException ignored) {
                    return new JSONObject();
                }
            }
        }
        return new JSONObject();
    }

    public static String buildToolResultsPrompt(String originalUserInput, String toolTranscript) {
        return originalUserInput
                + "\n\n[Hasil eksekusi tool MCP Server]\n"
                + toolTranscript
                + "\n\nBerdasarkan hasil tool MCP server di atas, berikan jawaban akhir yang jelas dalam bahasa Indonesia untuk layar TV.";
    }

    public static GeminiProtocol.ParsedError parseError(int httpCode, String responseBody) {
        String apiCode = "";
        String rawMsg = "";
        if (responseBody != null && !responseBody.trim().isEmpty()) {
            try {
                JSONObject root = new JSONObject(responseBody);
                JSONObject err = root.optJSONObject("error");
                if (err != null) {
                    apiCode = err.optString("code", err.optString("type", ""));
                    rawMsg = err.optString("message", "");
                }
            } catch (JSONException ignored) {
                rawMsg = responseBody.trim();
            }
        }

        String lower = (apiCode + " " + rawMsg).toLowerCase(Locale.US);
        boolean retryable = httpCode == 503
                || httpCode == 500
                || httpCode == 502
                || httpCode == 504
                || httpCode == 429
                || lower.contains("all_accounts_inactive")
                || lower.contains("combo_exhausted")
                || lower.contains("pool_exhausted")
                || lower.contains("rate_limit")
                || lower.contains("no available route");

        String userMsg;
        if (httpCode == 401 || httpCode == 403 || lower.contains("invalid api key") || lower.contains("unauthorized")) {
            userMsg = "Kunci API HashMicro Alt belum valid atau ditolak. Periksa di menu Pengaturan.";
        } else if (httpCode == 400 && (lower.contains("model_not_supported") || lower.contains("not allowed"))) {
            userMsg = "Model ini tidak aktif untuk kunci Anda. Tekan Sinkron Model di Pengaturan untuk daftar terbaru.";
        } else if (httpCode == 429 || lower.contains("pool_exhausted") || lower.contains("rate_limit")) {
            userMsg = "Kuota/pool model ini di HashMicro sedang penuh. Coba model lain seperti GPT-6 Luna atau DS 4.1 HMX.";
        } else if (httpCode == 503 || lower.contains("all_accounts_inactive") || lower.contains("combo_exhausted")) {
            userMsg = "Model ini sedang tidak tersedia di gateway HashMicro. Coba pilih GPT-6 Luna atau DS 4.1 HMX.";
        } else {
            userMsg = "Gateway HashMicro gagal merespons (HTTP " + httpCode + "). Periksa koneksi internet TV.";
        }

        return new GeminiProtocol.ParsedError(httpCode, apiCode, rawMsg, userMsg, retryable, false);
    }
}
