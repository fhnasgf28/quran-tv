package com.keluarga.geminitv;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Dual-provider streaming HTTPS client supporting:
 *  1) HashMicro Alt (OpenAI Responses API /v1/responses with SSE streaming & dynamic /v1/models)
 *  2) Google Gemini Interactions API v1 (/v1/interactions?alt=sse with SSE streaming)
 *  3) Remote MCP Server (Streamable HTTP JSON-RPC 2.0, 4-step tool loop, 60s tool timeout,
 *     live progress updates, TV confirmation, and real HTTP request cancellation).
 */
public final class GeminiHttpClient {

    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int PRIMARY_READ_TIMEOUT_MS = 35_000;
    private static final int FALLBACK_READ_TIMEOUT_MS = 22_000;
    private static final int TEST_READ_TIMEOUT_MS = 12_000;
    public static final int MAX_MCP_TOOL_ROUNDS = 4;

    public static final class RequestHandle {
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private final AtomicReference<HttpURLConnection> activeConn = new AtomicReference<>(null);

        public void bindConnection(HttpURLConnection conn) {
            if (cancelled.get()) {
                if (conn != null) {
                    conn.disconnect();
                }
                return;
            }
            activeConn.set(conn);
        }

        public void clearConnection(HttpURLConnection conn) {
            activeConn.compareAndSet(conn, null);
        }

        public void cancel() {
            cancelled.set(true);
            HttpURLConnection conn = activeConn.getAndSet(null);
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Exception ignored) {
                    // ignore
                }
            }
        }

        public boolean isCancelled() {
            return cancelled.get();
        }
    }

    public interface ProgressListener {
        void onStatusUpdate(String statusMessage);
        void onStreamText(String partialDisplayText);
    }

    public static final class Credentials {
        public final String geminiApiKey;
        public final String hashmicroApiKey;
        public final String hashmicroBaseUrl;

        public Credentials(String geminiApiKey, String hashmicroApiKey, String hashmicroBaseUrl) {
            this.geminiApiKey = geminiApiKey == null ? "" : geminiApiKey.trim();
            this.hashmicroApiKey = hashmicroApiKey == null ? "" : hashmicroApiKey.trim();
            this.hashmicroBaseUrl = OpenAiResponsesProtocol.normalizeBaseUrl(hashmicroBaseUrl);
        }
    }

    public static final class McpConfig {
        public final boolean enabled;
        public final String endpointUrl;
        public final String bearerToken;
        public final String confirmMode;

        public McpConfig(boolean enabled, String endpointUrl, String bearerToken, String confirmMode) {
            this.enabled = enabled && McpClient.isValidEndpointUrl(endpointUrl);
            this.endpointUrl = McpClient.normalizeUrl(endpointUrl);
            this.bearerToken = bearerToken == null ? "" : bearerToken.trim();
            this.confirmMode = confirmMode == null ? AppPrefs.MCP_CONFIRM_WRITE_ONLY : confirmMode;
        }

        public static McpConfig disabled() {
            return new McpConfig(false, "", "", AppPrefs.MCP_CONFIRM_WRITE_ONLY);
        }
    }

    public interface ToolConfirmationHandler {
        boolean confirmToolExecution(McpClient.ToolDef tool, JSONObject arguments);
    }

    public static final class AskResult {
        public final boolean ok;
        public final boolean cancelled;
        public final String displayText;
        public final String interactionId;
        public final String usedModelId;
        public final boolean fallbackUsed;
        public final String mcpToolsUsed;
        public final String errorMessage;

        private AskResult(
                boolean ok,
                boolean cancelled,
                String displayText,
                String interactionId,
                String usedModelId,
                boolean fallbackUsed,
                String mcpToolsUsed,
                String errorMessage) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.displayText = displayText;
            this.interactionId = interactionId;
            this.usedModelId = usedModelId;
            this.fallbackUsed = fallbackUsed;
            this.mcpToolsUsed = mcpToolsUsed == null ? "" : mcpToolsUsed;
            this.errorMessage = errorMessage;
        }

        public static AskResult success(
                String displayText,
                String interactionId,
                String usedModelId,
                boolean fallbackUsed,
                String mcpToolsUsed) {
            return new AskResult(true, false, displayText, interactionId, usedModelId, fallbackUsed, mcpToolsUsed, "");
        }

        public static AskResult cancelled(String usedModelId) {
            return new AskResult(false, true, "", "", usedModelId, false, "", "Dibatalkan.");
        }

        public static AskResult failure(String errorMessage, String usedModelId) {
            return new AskResult(false, false, "", "", usedModelId, false, "", errorMessage);
        }
    }

    public static final class TestResult {
        public final boolean ok;
        public final String message;

        public TestResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    public static final class SyncModelsResult {
        public final boolean ok;
        public final List<String> modelIds;
        public final String message;

        public SyncModelsResult(boolean ok, List<String> modelIds, String message) {
            this.ok = ok;
            this.modelIds = modelIds == null ? Collections.emptyList() : modelIds;
            this.message = message;
        }
    }

    public static final class SseParseOutcome {
        public final String completedJson;
        public final String accumulatedText;

        public SseParseOutcome(String completedJson, String accumulatedText) {
            this.completedJson = completedJson == null ? "" : completedJson;
            this.accumulatedText = accumulatedText == null ? "" : accumulatedText;
        }
    }

    private static final class RawHttpResponse {
        final int statusCode;
        final String body;
        final String streamedText;
        final boolean timedOut;
        final boolean cancelled;
        final String ioError;

        RawHttpResponse(int statusCode, String body, String streamedText,
                        boolean timedOut, boolean cancelled, String ioError) {
            this.statusCode = statusCode;
            this.body = body;
            this.streamedText = streamedText == null ? "" : streamedText;
            this.timedOut = timedOut;
            this.cancelled = cancelled;
            this.ioError = ioError;
        }
    }

    private final McpClient mcpClient = new McpClient();

    public AskResult ask(
            Credentials creds,
            String preferredModelId,
            String userPrompt,
            String answerStyle,
            ChatHistoryStore.ChatThread priorThread,
            boolean autoFallback,
            McpConfig mcpConfig,
            ToolConfirmationHandler confirmHandler,
            ProgressListener progress,
            RequestHandle handle) {
        RequestHandle reqHandle = handle != null ? handle : new RequestHandle();
        List<McpClient.ToolDef> mcpTools = Collections.emptyList();
        String mcpSessionId = "";

        if (reqHandle.isCancelled()) {
            return AskResult.cancelled(preferredModelId);
        }

        if (mcpConfig != null && mcpConfig.enabled) {
            notifyStatus(progress, "Menghubungkan MCP server...");
            McpClient.DiscoverResult disc = mcpClient.discoverTools(
                    mcpConfig.endpointUrl, mcpConfig.bearerToken, reqHandle);
            if (reqHandle.isCancelled()) {
                return AskResult.cancelled(preferredModelId);
            }
            if (disc.ok && !disc.tools.isEmpty()) {
                mcpTools = disc.tools;
                mcpSessionId = disc.sessionId;
            }
        }

        notifyStatus(progress, GeminiModels.shortLabel(preferredModelId) + " sedang berpikir...");

        GeminiModels.Provider primaryProvider = GeminiModels.providerOf(preferredModelId);
        if (primaryProvider == GeminiModels.Provider.HASHMICRO_ALT) {
            return askHashmicroFirst(creds, preferredModelId, userPrompt, answerStyle,
                    priorThread, autoFallback, mcpConfig, mcpSessionId, mcpTools,
                    confirmHandler, progress, reqHandle);
        }
        return askGeminiFirst(creds, preferredModelId, userPrompt, answerStyle,
                priorThread, autoFallback, mcpConfig, mcpSessionId, mcpTools,
                confirmHandler, progress, reqHandle);
    }

    private AskResult askHashmicroFirst(
            Credentials creds,
            String modelId,
            String userPrompt,
            String answerStyle,
            ChatHistoryStore.ChatThread priorThread,
            boolean autoFallback,
            McpConfig mcpConfig,
            String mcpSessionId,
            List<McpClient.ToolDef> mcpTools,
            ToolConfirmationHandler confirmHandler,
            ProgressListener progress,
            RequestHandle handle) {
        if (creds.hashmicroApiKey.isEmpty()) {
            return AskResult.failure(
                    "Kunci API HashMicro Alt belum diatur. Buka Pengaturan -> Key HashMicro.",
                    modelId);
        }

        String fullInput = (priorThread != null && !priorThread.messages.isEmpty())
                ? ChatHistoryStore.buildCompactContextPrompt(priorThread, userPrompt, 4)
                : userPrompt;

        String activeModel = modelId;
        boolean fallbackUsed = false;

        RawHttpResponse primary = callOpenAiResponsesStreaming(
                creds.hashmicroBaseUrl, creds.hashmicroApiKey, activeModel,
                fullInput, answerStyle, mcpTools, PRIMARY_READ_TIMEOUT_MS, progress, handle);

        if (primary.cancelled || handle.isCancelled()) {
            return AskResult.cancelled(activeModel);
        }

        if (!isSuccess(primary) && autoFallback && isHashmicroFallbackEligible(primary)) {
            String sibling = GeminiModels.HASHMICRO_FALLBACK_PRIMARY.equals(modelId)
                    ? GeminiModels.HASHMICRO_FALLBACK_SECONDARY
                    : GeminiModels.HASHMICRO_FALLBACK_PRIMARY;
            notifyStatus(progress, "Server padat, beralih ke " + GeminiModels.shortLabel(sibling) + "...");
            RawHttpResponse sibResp = callOpenAiResponsesStreaming(
                    creds.hashmicroBaseUrl, creds.hashmicroApiKey, sibling,
                    fullInput, answerStyle, mcpTools, FALLBACK_READ_TIMEOUT_MS, progress, handle);
            if (sibResp.cancelled || handle.isCancelled()) {
                return AskResult.cancelled(sibling);
            }
            if (isSuccess(sibResp)) {
                primary = sibResp;
                activeModel = sibling;
                fallbackUsed = true;
            } else if (!creds.geminiApiKey.isEmpty()) {
                notifyStatus(progress, "Beralih ke Gemini 3.5 Flash-Lite...");
                RawHttpResponse gemFb = callGeminiInteractionsStreaming(
                        creds.geminiApiKey,
                        GeminiModels.GEMINI_FALLBACK_MODEL_ID,
                        fullInput,
                        answerStyle,
                        null,
                        mcpTools,
                        FALLBACK_READ_TIMEOUT_MS,
                        progress,
                        handle);
                if (gemFb.cancelled || handle.isCancelled()) {
                    return AskResult.cancelled(GeminiModels.GEMINI_FALLBACK_MODEL_ID);
                }
                if (isSuccess(gemFb)) {
                    return handleGeminiLoop(creds.geminiApiKey, GeminiModels.GEMINI_FALLBACK_MODEL_ID,
                            fullInput, answerStyle, gemFb, true,
                            mcpConfig, mcpSessionId, mcpTools, confirmHandler, progress, handle);
                }
            }
        }

        if (!isSuccess(primary)) {
            if (primary.timedOut) {
                return AskResult.failure(
                        "Model " + GeminiModels.shortLabel(modelId)
                                + " terlalu lama merespons. Coba GPT-6 Luna atau DS 4.1 HMX.",
                        modelId);
            }
            if (primary.ioError != null) {
                return AskResult.failure(
                        "Tidak bisa terhubung ke gateway HashMicro (" + primary.ioError + "). Cek Wi-Fi TV.",
                        modelId);
            }
            return AskResult.failure(
                    OpenAiResponsesProtocol.parseError(primary.statusCode, primary.body).userMessage,
                    modelId);
        }

        return handleHashmicroLoop(creds.hashmicroBaseUrl, creds.hashmicroApiKey, activeModel,
                fullInput, answerStyle, primary, fallbackUsed,
                mcpConfig, mcpSessionId, mcpTools, confirmHandler, progress, handle);
    }

    private AskResult handleHashmicroLoop(
            String baseUrl,
            String apiKey,
            String usedModelId,
            String originalInput,
            String answerStyle,
            RawHttpResponse firstResp,
            boolean fallbackUsed,
            McpConfig mcpConfig,
            String mcpSessionId,
            List<McpClient.ToolDef> mcpTools,
            ToolConfirmationHandler confirmHandler,
            ProgressListener progress,
            RequestHandle handle) {
        try {
            OpenAiResponsesProtocol.ParsedResponse parsed = parseOaiOrFallbackText(firstResp);
            StringBuilder usedTools = new StringBuilder();
            StringBuilder transcript = new StringBuilder();
            int round = 0;

            while (!parsed.functionCalls.isEmpty()
                    && mcpConfig != null && mcpConfig.enabled
                    && round < MAX_MCP_TOOL_ROUNDS
                    && !handle.isCancelled()) {
                round++;
                executeFunctionCalls(parsed.functionCalls, mcpConfig, mcpSessionId, mcpTools,
                        confirmHandler, progress, round, handle, usedTools, transcript);
                if (handle.isCancelled()) {
                    return AskResult.cancelled(usedModelId);
                }

                notifyStatus(progress, "Merangkum hasil dari MCP server...");
                String followupInput = OpenAiResponsesProtocol.buildToolResultsPrompt(
                        originalInput, transcript.toString());
                RawHttpResponse nextResp = callOpenAiResponsesStreaming(
                        baseUrl, apiKey, usedModelId, followupInput, answerStyle,
                        round < MAX_MCP_TOOL_ROUNDS ? mcpTools : null,
                        PRIMARY_READ_TIMEOUT_MS, progress, handle);
                if (nextResp.cancelled || handle.isCancelled()) {
                    return AskResult.cancelled(usedModelId);
                }
                if (!isSuccess(nextResp)) {
                    return AskResult.success(
                            "Hasil dari server MCP:\n" + transcript.toString().trim(),
                            parsed.responseId, usedModelId, fallbackUsed, usedTools.toString());
                }
                parsed = parseOaiOrFallbackText(nextResp);
            }

            if (handle.isCancelled()) {
                return AskResult.cancelled(usedModelId);
            }
            if (parsed.displayText.isEmpty()) {
                if (transcript.length() > 0) {
                    return AskResult.success(transcript.toString().trim(), parsed.responseId,
                            usedModelId, fallbackUsed, usedTools.toString());
                }
                return AskResult.failure(
                        "Server mengembalikan jawaban kosong. Silakan ulangi atau ganti model.",
                        usedModelId);
            }
            return AskResult.success(parsed.displayText, parsed.responseId,
                    usedModelId, fallbackUsed, usedTools.toString());
        } catch (Exception e) {
            return AskResult.failure("Format jawaban gateway tidak dikenali.", usedModelId);
        }
    }

    private AskResult askGeminiFirst(
            Credentials creds,
            String preferredModelId,
            String userPrompt,
            String answerStyle,
            ChatHistoryStore.ChatThread priorThread,
            boolean autoFallback,
            McpConfig mcpConfig,
            String mcpSessionId,
            List<McpClient.ToolDef> mcpTools,
            ToolConfirmationHandler confirmHandler,
            ProgressListener progress,
            RequestHandle handle) {
        if (creds.geminiApiKey.isEmpty()) {
            return AskResult.failure(
                    "Kunci API Google Gemini belum diisi. Buka Pengaturan lalu pilih Key Gemini.",
                    preferredModelId);
        }

        long now = System.currentTimeMillis();
        String prevId = null;
        String inputPayload = userPrompt;

        if (priorThread != null && !priorThread.messages.isEmpty()) {
            if (GeminiProtocol.canReusePreviousInteraction(
                    priorThread.lastInteractionId,
                    priorThread.lastModelId,
                    preferredModelId,
                    priorThread.updatedAtMs,
                    now)) {
                prevId = priorThread.lastInteractionId;
            } else {
                inputPayload = ChatHistoryStore.buildCompactContextPrompt(priorThread, userPrompt, 4);
            }
        }

        RawHttpResponse primary = callGeminiInteractionsStreaming(
                creds.geminiApiKey, preferredModelId, inputPayload, answerStyle, prevId,
                mcpTools, PRIMARY_READ_TIMEOUT_MS, progress, handle);

        if (primary.cancelled || handle.isCancelled()) {
            return AskResult.cancelled(preferredModelId);
        }

        if (prevId != null && !primary.timedOut && primary.statusCode >= 400) {
            GeminiProtocol.ParsedError err = GeminiProtocol.parseApiError(primary.statusCode, primary.body);
            if (err.staleInteractionError) {
                inputPayload = ChatHistoryStore.buildCompactContextPrompt(priorThread, userPrompt, 4);
                primary = callGeminiInteractionsStreaming(
                        creds.geminiApiKey, preferredModelId, inputPayload, answerStyle, null,
                        mcpTools, PRIMARY_READ_TIMEOUT_MS, progress, handle);
            }
        }

        if (primary.cancelled || handle.isCancelled()) {
            return AskResult.cancelled(preferredModelId);
        }

        if (isSuccess(primary)) {
            return handleGeminiLoop(creds.geminiApiKey, preferredModelId, inputPayload, answerStyle,
                    primary, false, mcpConfig, mcpSessionId, mcpTools, confirmHandler, progress, handle);
        }

        if (autoFallback && !GeminiModels.GEMINI_FALLBACK_MODEL_ID.equals(preferredModelId)
                && isGeminiFallbackEligible(primary)) {
            notifyStatus(progress, "Server ramai, beralih ke Gemini 3.5 Flash-Lite...");
            String fallbackInput = (priorThread != null && !priorThread.messages.isEmpty())
                    ? ChatHistoryStore.buildCompactContextPrompt(priorThread, userPrompt, 4)
                    : userPrompt;
            RawHttpResponse fb = callGeminiInteractionsStreaming(
                    creds.geminiApiKey,
                    GeminiModels.GEMINI_FALLBACK_MODEL_ID,
                    fallbackInput,
                    answerStyle,
                    null,
                    mcpTools,
                    FALLBACK_READ_TIMEOUT_MS,
                    progress,
                    handle);
            if (fb.cancelled || handle.isCancelled()) {
                return AskResult.cancelled(GeminiModels.GEMINI_FALLBACK_MODEL_ID);
            }
            if (isSuccess(fb)) {
                return handleGeminiLoop(creds.geminiApiKey, GeminiModels.GEMINI_FALLBACK_MODEL_ID,
                        fallbackInput, answerStyle, fb, true,
                        mcpConfig, mcpSessionId, mcpTools, confirmHandler, progress, handle);
            }
        }

        if (primary.timedOut) {
            return AskResult.failure(
                    "Model " + GeminiModels.shortLabel(preferredModelId)
                            + " terlalu lama merespons. Coba ulangi atau pilih 3.5 Flash-Lite.",
                    preferredModelId);
        }
        if (primary.ioError != null) {
            return AskResult.failure(
                    "Tidak bisa terhubung ke internet (" + primary.ioError + "). Cek Wi-Fi TV.",
                    preferredModelId);
        }
        return AskResult.failure(
                GeminiProtocol.parseApiError(primary.statusCode, primary.body).userMessage,
                preferredModelId);
    }

    private AskResult handleGeminiLoop(
            String apiKey,
            String usedModelId,
            String originalInput,
            String answerStyle,
            RawHttpResponse firstResp,
            boolean fallbackUsed,
            McpConfig mcpConfig,
            String mcpSessionId,
            List<McpClient.ToolDef> mcpTools,
            ToolConfirmationHandler confirmHandler,
            ProgressListener progress,
            RequestHandle handle) {
        try {
            GeminiProtocol.ParsedInteraction parsed = parseGeminiOrFallbackText(firstResp);
            StringBuilder usedTools = new StringBuilder();
            StringBuilder transcript = new StringBuilder();
            int round = 0;

            while (!parsed.functionCalls.isEmpty()
                    && mcpConfig != null && mcpConfig.enabled
                    && round < MAX_MCP_TOOL_ROUNDS
                    && !handle.isCancelled()) {
                round++;
                executeFunctionCalls(parsed.functionCalls, mcpConfig, mcpSessionId, mcpTools,
                        confirmHandler, progress, round, handle, usedTools, transcript);
                if (handle.isCancelled()) {
                    return AskResult.cancelled(usedModelId);
                }

                notifyStatus(progress, "Merangkum hasil dari MCP server...");
                String followupInput = OpenAiResponsesProtocol.buildToolResultsPrompt(
                        originalInput, transcript.toString());
                RawHttpResponse nextResp = callGeminiInteractionsStreaming(
                        apiKey, usedModelId, followupInput, answerStyle, null,
                        round < MAX_MCP_TOOL_ROUNDS ? mcpTools : null,
                        PRIMARY_READ_TIMEOUT_MS, progress, handle);
                if (nextResp.cancelled || handle.isCancelled()) {
                    return AskResult.cancelled(usedModelId);
                }
                if (!isSuccess(nextResp)) {
                    return AskResult.success(
                            "Hasil dari server MCP:\n" + transcript.toString().trim(),
                            parsed.interactionId, usedModelId, fallbackUsed, usedTools.toString());
                }
                parsed = parseGeminiOrFallbackText(nextResp);
            }

            if (handle.isCancelled()) {
                return AskResult.cancelled(usedModelId);
            }
            if (parsed.displayText.isEmpty()) {
                if (transcript.length() > 0) {
                    return AskResult.success(transcript.toString().trim(), parsed.interactionId,
                            usedModelId, fallbackUsed, usedTools.toString());
                }
                return AskResult.failure(
                        "Gemini mengembalikan jawaban kosong. Silakan ulangi pertanyaan.",
                        usedModelId);
            }
            return AskResult.success(parsed.displayText, parsed.interactionId,
                    usedModelId, fallbackUsed, usedTools.toString());
        } catch (Exception e) {
            return AskResult.failure("Format jawaban server tidak dikenali.", usedModelId);
        }
    }

    private void executeFunctionCalls(
            List<OpenAiResponsesProtocol.FunctionCall> calls,
            McpConfig mcpConfig,
            String mcpSessionId,
            List<McpClient.ToolDef> mcpTools,
            ToolConfirmationHandler confirmHandler,
            ProgressListener progress,
            int round,
            RequestHandle handle,
            StringBuilder usedToolsOut,
            StringBuilder transcriptOut) {
        for (OpenAiResponsesProtocol.FunctionCall call : calls) {
            if (handle.isCancelled()) {
                return;
            }
            McpClient.ToolDef def = findTool(mcpTools, call.name);
            String shortTool = shortToolDisplayName(call.name);
            boolean needConfirm = McpClient.shouldRequireConfirmation(def, mcpConfig.confirmMode);
            boolean approved = true;
            if (needConfirm) {
                notifyStatus(progress, "Menunggu konfirmasi untuk " + shortTool + "...");
                approved = confirmHandler != null
                        && confirmHandler.confirmToolExecution(
                                def != null ? def : new McpClient.ToolDef(call.name, "", null, false),
                                call.arguments);
            }
            if (handle.isCancelled()) {
                return;
            }
            if (!approved) {
                transcriptOut.append("Tool ").append(call.name)
                        .append(": dibatalkan oleh pengguna di TV.\n");
                continue;
            }
            notifyStatus(progress, "Menjalankan " + shortTool + " (" + round + "/" + MAX_MCP_TOOL_ROUNDS + ")...");
            McpClient.CallResult callRes = mcpClient.callTool(
                    mcpConfig.endpointUrl, mcpConfig.bearerToken, mcpSessionId,
                    call.name, call.arguments, handle);
            if (handle.isCancelled()) {
                return;
            }
            if (usedToolsOut.length() > 0) {
                usedToolsOut.append(", ");
            }
            usedToolsOut.append(shortTool);
            transcriptOut.append("Tool ").append(call.name).append(": ")
                    .append(callRes.ok ? callRes.outputText : ("ERROR: " + callRes.errorMessage))
                    .append("\n");
        }
    }

    public static String shortToolDisplayName(String fullName) {
        if (fullName == null) {
            return "";
        }
        String s = fullName.trim();
        int idx = s.indexOf('-');
        if (s.startsWith("server-gateway-") && s.length() > "server-gateway-".length()) {
            return s.substring("server-gateway-".length());
        }
        return idx > 0 && s.length() > 24 ? s.substring(s.lastIndexOf('-') + 1) : s;
    }

    private static OpenAiResponsesProtocol.ParsedResponse parseOaiOrFallbackText(RawHttpResponse resp)
            throws JSONException {
        if (resp.body != null && !resp.body.trim().isEmpty()) {
            OpenAiResponsesProtocol.ParsedResponse parsed = OpenAiResponsesProtocol.parseResponse(resp.body);
            if (!parsed.displayText.isEmpty() || !parsed.functionCalls.isEmpty()) {
                return parsed;
            }
        }
        String clean = GeminiProtocol.cleanForTvDisplay(resp.streamedText);
        return new OpenAiResponsesProtocol.ParsedResponse("", "completed", "", resp.streamedText, clean, Collections.emptyList());
    }

    private static GeminiProtocol.ParsedInteraction parseGeminiOrFallbackText(RawHttpResponse resp)
            throws JSONException {
        if (resp.body != null && !resp.body.trim().isEmpty()) {
            GeminiProtocol.ParsedInteraction parsed = GeminiProtocol.parseInteractionResponse(resp.body);
            if (!parsed.displayText.isEmpty() || !parsed.functionCalls.isEmpty()) {
                return parsed;
            }
        }
        String clean = GeminiProtocol.cleanForTvDisplay(resp.streamedText);
        return new GeminiProtocol.ParsedInteraction("", "completed", resp.streamedText, clean, Collections.emptyList());
    }

    /**
     * Parses an OpenAI Responses API SSE stream line-by-line, emitting text deltas in real time.
     */
    public static SseParseOutcome parseOpenAiSseStream(
            BufferedReader reader,
            ProgressListener progress,
            RequestHandle handle) throws IOException {
        StringBuilder textAcc = new StringBuilder();
        String completedJson = "";
        long lastEmitMs = 0L;
        String line;

        while ((line = reader.readLine()) != null) {
            if (handle != null && handle.isCancelled()) {
                break;
            }
            String trimmed = line.trim();
            if (!trimmed.startsWith("data:")) {
                continue;
            }
            String data = trimmed.substring(5).trim();
            if (data.isEmpty() || "[DONE]".equals(data) || !data.startsWith("{")) {
                continue;
            }
            try {
                JSONObject ev = new JSONObject(data);
                String type = ev.optString("type", "");
                if ("response.output_text.delta".equals(type)) {
                    String delta = ev.optString("delta", "");
                    if (!delta.isEmpty()) {
                        textAcc.append(delta);
                        long now = System.currentTimeMillis();
                        if (progress != null && (now - lastEmitMs >= 70L || textAcc.length() < 40)) {
                            lastEmitMs = now;
                            progress.onStreamText(GeminiProtocol.cleanForTvDisplay(textAcc.toString()));
                        }
                    }
                } else if ("response.completed".equals(type)) {
                    JSONObject r = ev.optJSONObject("response");
                    if (r != null) {
                        completedJson = r.toString();
                    }
                }
            } catch (JSONException ignored) {
                // skip malformed chunk
            }
        }
        if (progress != null && textAcc.length() > 0 && (handle == null || !handle.isCancelled())) {
            progress.onStreamText(GeminiProtocol.cleanForTvDisplay(textAcc.toString()));
        }
        return new SseParseOutcome(completedJson, textAcc.toString());
    }

    /**
     * Parses a Google Gemini Interactions API SSE stream (?alt=sse), emitting text deltas in real time.
     */
    public static SseParseOutcome parseGeminiSseStream(
            BufferedReader reader,
            ProgressListener progress,
            RequestHandle handle) throws IOException {
        StringBuilder textAcc = new StringBuilder();
        String completedJson = "";
        long lastEmitMs = 0L;
        String line;

        while ((line = reader.readLine()) != null) {
            if (handle != null && handle.isCancelled()) {
                break;
            }
            String trimmed = line.trim();
            if (!trimmed.startsWith("data:")) {
                continue;
            }
            String data = trimmed.substring(5).trim();
            if (data.isEmpty() || "[DONE]".equals(data) || !data.startsWith("{")) {
                continue;
            }
            try {
                JSONObject ev = new JSONObject(data);
                String evType = ev.optString("event_type", "");
                if ("step.delta".equals(evType)) {
                    JSONObject delta = ev.optJSONObject("delta");
                    if (delta != null && "text".equals(delta.optString("type"))) {
                        String chunk = delta.optString("text", "");
                        if (!chunk.isEmpty()) {
                            textAcc.append(chunk);
                            long now = System.currentTimeMillis();
                            if (progress != null && (now - lastEmitMs >= 70L || textAcc.length() < 40)) {
                                lastEmitMs = now;
                                progress.onStreamText(GeminiProtocol.cleanForTvDisplay(textAcc.toString()));
                            }
                        }
                    }
                } else if ("interaction.completed".equals(evType)) {
                    JSONObject inter = ev.optJSONObject("interaction");
                    if (inter != null) {
                        completedJson = inter.toString();
                    }
                }
            } catch (JSONException ignored) {
                // skip malformed chunk
            }
        }
        if (progress != null && textAcc.length() > 0 && (handle == null || !handle.isCancelled())) {
            progress.onStreamText(GeminiProtocol.cleanForTvDisplay(textAcc.toString()));
        }
        return new SseParseOutcome(completedJson, textAcc.toString());
    }

    private RawHttpResponse callOpenAiResponsesStreaming(
            String baseUrl,
            String apiKey,
            String modelId,
            String input,
            String answerStyle,
            List<McpClient.ToolDef> mcpTools,
            int readTimeoutMs,
            ProgressListener progress,
            RequestHandle handle) {
        HttpURLConnection conn = null;
        try {
            if (handle.isCancelled()) {
                return new RawHttpResponse(0, "", "", false, true, null);
            }
            JSONObject payload = OpenAiResponsesProtocol.buildCreateResponsePayload(
                    modelId, input, answerStyle, mcpTools, true);
            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);

            URL url = new URL(OpenAiResponsesProtocol.responsesEndpoint(baseUrl));
            conn = (HttpURLConnection) url.openConnection();
            handle.bindConnection(conn);
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(readTimeoutMs);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(bytes.length);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "text/event-stream, application/json");
            conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
            conn.setRequestProperty("User-Agent", "GeminiTV/1.3");

            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
                os.flush();
            }

            int code = conn.getResponseCode();
            if (code >= 400) {
                String errBody = readStream(conn.getErrorStream());
                return new RawHttpResponse(code, errBody, "", false, handle.isCancelled(), null);
            }

            String ct = conn.getContentType();
            if (ct != null && ct.toLowerCase(java.util.Locale.US).contains("text/event-stream")) {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    SseParseOutcome outcome = parseOpenAiSseStream(br, progress, handle);
                    return new RawHttpResponse(code, outcome.completedJson, outcome.accumulatedText,
                            false, handle.isCancelled(), null);
                }
            }
            String body = readStream(conn.getInputStream());
            return new RawHttpResponse(code, body, "", false, handle.isCancelled(), null);
        } catch (SocketTimeoutException e) {
            return new RawHttpResponse(0, "", "", true, handle.isCancelled(), "timeout");
        } catch (Exception e) {
            if (handle.isCancelled()) {
                return new RawHttpResponse(0, "", "", false, true, null);
            }
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return new RawHttpResponse(0, "", "", false, false, msg);
        } finally {
            handle.clearConnection(conn);
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private RawHttpResponse callGeminiInteractionsStreaming(
            String apiKey,
            String modelId,
            String input,
            String answerStyle,
            String previousInteractionId,
            List<McpClient.ToolDef> mcpTools,
            int readTimeoutMs,
            ProgressListener progress,
            RequestHandle handle) {
        HttpURLConnection conn = null;
        try {
            if (handle.isCancelled()) {
                return new RawHttpResponse(0, "", "", false, true, null);
            }
            JSONObject payload = GeminiProtocol.buildCreateInteractionPayload(
                    modelId, input, answerStyle, previousInteractionId, mcpTools, true);
            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);

            URL url = new URL(GeminiProtocol.INTERACTIONS_STREAM_ENDPOINT);
            conn = (HttpURLConnection) url.openConnection();
            handle.bindConnection(conn);
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(readTimeoutMs);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(bytes.length);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "text/event-stream, application/json");
            conn.setRequestProperty("x-goog-api-key", apiKey.trim());
            conn.setRequestProperty("User-Agent", "GeminiTV/1.3");

            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
                os.flush();
            }

            int code = conn.getResponseCode();
            if (code >= 400) {
                String errBody = readStream(conn.getErrorStream());
                return new RawHttpResponse(code, errBody, "", false, handle.isCancelled(), null);
            }

            String ct = conn.getContentType();
            if (ct != null && ct.toLowerCase(java.util.Locale.US).contains("text/event-stream")) {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    SseParseOutcome outcome = parseGeminiSseStream(br, progress, handle);
                    return new RawHttpResponse(code, outcome.completedJson, outcome.accumulatedText,
                            false, handle.isCancelled(), null);
                }
            }
            String body = readStream(conn.getInputStream());
            return new RawHttpResponse(code, body, "", false, handle.isCancelled(), null);
        } catch (SocketTimeoutException e) {
            return new RawHttpResponse(0, "", "", true, handle.isCancelled(), "timeout");
        } catch (Exception e) {
            if (handle.isCancelled()) {
                return new RawHttpResponse(0, "", "", false, true, null);
            }
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return new RawHttpResponse(0, "", "", false, false, msg);
        } finally {
            handle.clearConnection(conn);
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    public McpClient.DiscoverResult testMcpConnection(String endpointUrl, String bearerToken) {
        return mcpClient.discoverTools(endpointUrl, bearerToken, null);
    }

    public SyncModelsResult syncHashmicroModels(String baseUrl, String hashmicroApiKey) {
        if (hashmicroApiKey == null || hashmicroApiKey.trim().isEmpty()) {
            return new SyncModelsResult(false, Collections.emptyList(), "Kunci HashMicro Alt masih kosong.");
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(OpenAiResponsesProtocol.modelsEndpoint(baseUrl));
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(TEST_READ_TIMEOUT_MS);
            conn.setRequestProperty("Authorization", "Bearer " + hashmicroApiKey.trim());
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "GeminiTV/1.3");

            int code = conn.getResponseCode();
            String body = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code >= 200 && code < 300) {
                List<String> ids = GeminiModels.parseDynamicModelListJson(body);
                if (ids.isEmpty()) {
                    return new SyncModelsResult(false, ids, "Server aktif tetapi daftar model kosong.");
                }
                return new SyncModelsResult(true, ids,
                        "Tersinkron! " + ids.size() + " model HashMicro Alt siap dipilih.");
            }
            return new SyncModelsResult(false, Collections.emptyList(),
                    OpenAiResponsesProtocol.parseError(code, body).userMessage);
        } catch (SocketTimeoutException e) {
            return new SyncModelsResult(false, Collections.emptyList(), "Timeout saat sinkron model HashMicro.");
        } catch (IOException e) {
            return new SyncModelsResult(false, Collections.emptyList(), "Gagal terhubung ke HashMicro: " + e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    public TestResult testConnections(Credentials creds) {
        StringBuilder sb = new StringBuilder();
        boolean anyOk = false;

        if (!creds.hashmicroApiKey.isEmpty()) {
            SyncModelsResult hm = syncHashmicroModels(creds.hashmicroBaseUrl, creds.hashmicroApiKey);
            if (hm.ok) {
                anyOk = true;
                sb.append("HashMicro Alt: OK (").append(hm.modelIds.size()).append(" model). ");
            } else {
                sb.append("HashMicro Alt: Gagal (").append(hm.message).append("). ");
            }
        }

        if (!creds.geminiApiKey.isEmpty()) {
            TestResult gm = testGeminiApiKey(creds.geminiApiKey);
            if (gm.ok) {
                anyOk = true;
                sb.append("Gemini Free: OK.");
            } else {
                sb.append("Gemini Free: ").append(gm.message);
            }
        }

        if (sb.length() == 0) {
            return new TestResult(false, "Belum ada kunci API yang diatur.");
        }
        return new TestResult(anyOk, sb.toString().trim());
    }

    public TestResult testGeminiApiKey(String apiKey) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            return new TestResult(false, "Kunci Gemini kosong.");
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(GeminiProtocol.MODELS_TEST_ENDPOINT);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(TEST_READ_TIMEOUT_MS);
            conn.setRequestProperty("x-goog-api-key", apiKey.trim());
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "GeminiTV/1.3");

            int code = conn.getResponseCode();
            String body = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code >= 200 && code < 300) {
                return new TestResult(true, "Terhubung ke Free Tier Rp 0.");
            }
            return new TestResult(false, GeminiProtocol.parseApiError(code, body).userMessage);
        } catch (SocketTimeoutException e) {
            return new TestResult(false, "Timeout ke server Google.");
        } catch (IOException e) {
            return new TestResult(false, "Gagal terhubung: " + e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static McpClient.ToolDef findTool(List<McpClient.ToolDef> tools, String name) {
        if (tools == null || name == null) {
            return null;
        }
        for (McpClient.ToolDef t : tools) {
            if (name.equals(t.name)) {
                return t;
            }
        }
        return null;
    }

    private static void notifyStatus(ProgressListener progress, String msg) {
        if (progress != null && msg != null) {
            progress.onStatusUpdate(msg);
        }
    }

    private static boolean isSuccess(RawHttpResponse resp) {
        return !resp.timedOut && !resp.cancelled && resp.ioError == null
                && resp.statusCode >= 200 && resp.statusCode < 300;
    }

    private boolean isHashmicroFallbackEligible(RawHttpResponse resp) {
        if (resp.timedOut) {
            return true;
        }
        if (resp.ioError != null || resp.cancelled) {
            return false;
        }
        return OpenAiResponsesProtocol.parseError(resp.statusCode, resp.body).retryableWithFallback;
    }

    private boolean isGeminiFallbackEligible(RawHttpResponse resp) {
        if (resp.timedOut) {
            return true;
        }
        if (resp.ioError != null || resp.cancelled) {
            return false;
        }
        return GeminiProtocol.parseApiError(resp.statusCode, resp.body).retryableWithFallback;
    }

    private static String readStream(InputStream is) throws IOException {
        if (is == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }
}
