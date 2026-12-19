package com.keluarga.geminitv;

import org.json.JSONArray;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Ultra-lightweight pure-Java MCP Streamable HTTP (JSON-RPC 2.0) client.
 * Compatible with FastMCP, Rust rmcp/axum, Node MCP SDK, and Cloudflare Tunnel HTTPS endpoints.
 * Supports both application/json and text/event-stream (SSE) responses, with 0 MB idle memory.
 */
public final class McpClient {

    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int DISCOVER_READ_TIMEOUT_MS = 15_000;
    public static final int CALL_READ_TIMEOUT_MS = 60_000; // 60s for multi-step tools like oc_agent_run
    private static final String MCP_PROTOCOL_VERSION = "2025-03-26";

    public static final class ToolDef {
        public final String name;
        public final String description;
        public final JSONObject inputSchema;
        public final boolean readOnly;

        public ToolDef(String name, String description, JSONObject inputSchema, boolean readOnly) {
            this.name = name;
            this.description = description == null ? "" : description;
            this.inputSchema = inputSchema != null ? inputSchema : defaultObjectSchema();
            this.readOnly = readOnly;
        }

        private static JSONObject defaultObjectSchema() {
            JSONObject o = new JSONObject();
            try {
                o.put("type", "object");
                o.put("properties", new JSONObject());
            } catch (JSONException ignored) {
                // ignore
            }
            return o;
        }
    }

    public static final class DiscoverResult {
        public final boolean ok;
        public final String sessionId;
        public final List<ToolDef> tools;
        public final String message;

        public DiscoverResult(boolean ok, String sessionId, List<ToolDef> tools, String message) {
            this.ok = ok;
            this.sessionId = sessionId == null ? "" : sessionId;
            this.tools = tools == null ? Collections.emptyList() : tools;
            this.message = message == null ? "" : message;
        }
    }

    public static final class CallResult {
        public final boolean ok;
        public final String outputText;
        public final String errorMessage;

        public CallResult(boolean ok, String outputText, String errorMessage) {
            this.ok = ok;
            this.outputText = outputText == null ? "" : outputText;
            this.errorMessage = errorMessage == null ? "" : errorMessage;
        }
    }

    private static final class RpcResponse {
        final int httpCode;
        final String sessionId;
        final JSONObject json;
        final String error;

        RpcResponse(int httpCode, String sessionId, JSONObject json, String error) {
            this.httpCode = httpCode;
            this.sessionId = sessionId == null ? "" : sessionId;
            this.json = json;
            this.error = error;
        }
    }

    public static String normalizeUrl(String rawUrl) {
        if (rawUrl == null) {
            return "";
        }
        String s = rawUrl.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    public static boolean isValidEndpointUrl(String rawUrl) {
        String s = normalizeUrl(rawUrl);
        return s.startsWith("https://") && s.length() > "https://a.b".length();
    }

    public DiscoverResult discoverTools(String endpointUrl, String bearerToken) {
        return discoverTools(endpointUrl, bearerToken, null);
    }

    public DiscoverResult discoverTools(
            String endpointUrl,
            String bearerToken,
            GeminiHttpClient.RequestHandle handle) {
        String url = normalizeUrl(endpointUrl);
        if (!isValidEndpointUrl(url)) {
            return new DiscoverResult(false, "", Collections.emptyList(),
                    "URL MCP harus diawali https:// (misal https://mcp.domain.com/mcp).");
        }
        if (handle != null && handle.isCancelled()) {
            return new DiscoverResult(false, "", Collections.emptyList(), "Dibatalkan.");
        }

        String sessionId = "";
        try {
            // Step 1: MCP initialize handshake
            JSONObject initParams = new JSONObject();
            initParams.put("protocolVersion", MCP_PROTOCOL_VERSION);
            initParams.put("capabilities", new JSONObject());
            JSONObject clientInfo = new JSONObject();
            clientInfo.put("name", "gemini-tv");
            clientInfo.put("version", "1.3");
            initParams.put("clientInfo", clientInfo);

            RpcResponse initResp = sendRpc(url, bearerToken, "", "initialize", initParams, 1,
                    DISCOVER_READ_TIMEOUT_MS, handle);
            if (initResp.error != null) {
                return new DiscoverResult(false, "", Collections.emptyList(), initResp.error);
            }
            sessionId = initResp.sessionId;

            sendNotificationQuietly(url, bearerToken, sessionId, "notifications/initialized");

            // Step 2: tools/list
            RpcResponse listResp = sendRpc(url, bearerToken, sessionId, "tools/list", new JSONObject(), 2,
                    DISCOVER_READ_TIMEOUT_MS, handle);
            if (listResp.error != null) {
                return new DiscoverResult(false, sessionId, Collections.emptyList(), listResp.error);
            }
            if (!listResp.sessionId.isEmpty()) {
                sessionId = listResp.sessionId;
            }
            List<ToolDef> tools = parseToolsList(listResp.json);
            if (tools.isEmpty()) {
                return new DiscoverResult(true, sessionId, tools,
                        "Terhubung ke MCP Server, tetapi belum ada tool terdaftar.");
            }
            StringBuilder names = new StringBuilder();
            int show = Math.min(tools.size(), 4);
            for (int i = 0; i < show; i++) {
                if (i > 0) {
                    names.append(", ");
                }
                names.append(tools.get(i).name);
            }
            if (tools.size() > show) {
                names.append(" (+").append(tools.size() - show).append(")");
            }
            return new DiscoverResult(true, sessionId, tools,
                    "Terhubung! " + tools.size() + " tool MCP siap: " + names);
        } catch (Exception e) {
            return new DiscoverResult(false, sessionId, Collections.emptyList(),
                    "Gagal inisialisasi MCP: " + e.getMessage());
        }
    }

    public CallResult callTool(
            String endpointUrl,
            String bearerToken,
            String sessionId,
            String toolName,
            JSONObject arguments) {
        return callTool(endpointUrl, bearerToken, sessionId, toolName, arguments, null);
    }

    public CallResult callTool(
            String endpointUrl,
            String bearerToken,
            String sessionId,
            String toolName,
            JSONObject arguments,
            GeminiHttpClient.RequestHandle handle) {
        String url = normalizeUrl(endpointUrl);
        if (!isValidEndpointUrl(url)) {
            return new CallResult(false, "", "URL MCP tidak valid (wajib https://).");
        }
        if (handle != null && handle.isCancelled()) {
            return new CallResult(false, "", "Dibatalkan oleh pengguna.");
        }
        try {
            JSONObject params = new JSONObject();
            params.put("name", toolName);
            params.put("arguments", arguments != null ? arguments : new JSONObject());
            RpcResponse resp = sendRpc(url, bearerToken, sessionId, "tools/call", params, 3,
                    CALL_READ_TIMEOUT_MS, handle);
            if (resp.error != null) {
                return new CallResult(false, "", resp.error);
            }
            return parseToolCallResult(resp.json);
        } catch (Exception e) {
            return new CallResult(false, "", "Gagal memanggil tool " + toolName + ": " + e.getMessage());
        }
    }

    public static List<ToolDef> parseToolsList(JSONObject rpcJson) {
        List<ToolDef> out = new ArrayList<>();
        if (rpcJson == null) {
            return out;
        }
        JSONObject result = rpcJson.optJSONObject("result");
        if (result == null) {
            return out;
        }
        JSONArray tools = result.optJSONArray("tools");
        if (tools == null) {
            return out;
        }
        for (int i = 0; i < tools.length(); i++) {
            JSONObject t = tools.optJSONObject(i);
            if (t == null) {
                continue;
            }
            String name = t.optString("name", "").trim();
            if (name.isEmpty()) {
                continue;
            }
            String desc = t.optString("description", "").trim();
            JSONObject schema = t.optJSONObject("inputSchema");
            if (schema == null) {
                schema = t.optJSONObject("input_schema");
            }
            boolean readOnly = inferReadOnly(name, t.optJSONObject("annotations"));
            out.add(new ToolDef(name, desc, schema, readOnly));
        }
        return out;
    }

    public static CallResult parseToolCallResult(JSONObject rpcJson) {
        if (rpcJson == null) {
            return new CallResult(false, "", "Respons MCP kosong.");
        }
        JSONObject err = rpcJson.optJSONObject("error");
        if (err != null) {
            return new CallResult(false, "", err.optString("message", "Error JSON-RPC dari MCP server."));
        }
        JSONObject result = rpcJson.optJSONObject("result");
        if (result == null) {
            return new CallResult(false, "", "Field result tidak ditemukan di respons MCP.");
        }
        boolean isError = result.optBoolean("isError", false);
        StringBuilder sb = new StringBuilder();
        JSONArray content = result.optJSONArray("content");
        if (content != null) {
            for (int i = 0; i < content.length(); i++) {
                JSONObject item = content.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String txt = item.optString("text", "");
                if (!txt.isEmpty()) {
                    if (sb.length() > 0) {
                        sb.append("\n");
                    }
                    sb.append(txt);
                }
            }
        }
        if (sb.length() == 0 && result.has("structuredContent")) {
            sb.append(String.valueOf(result.opt("structuredContent")));
        }
        String text = sb.toString().trim();
        if (text.isEmpty()) {
            text = isError ? "Tool MCP mengembalikan error." : "Berhasil dijalankan (tanpa teks keluaran).";
        }
        if (text.length() > 4000) {
            text = text.substring(0, 3997) + "...";
        }
        return isError ? new CallResult(false, "", text) : new CallResult(true, text, "");
    }

    /**
     * Parses either direct JSON or MCP Streamable HTTP SSE ("data: {...}") body into JSONObject.
     */
    public static JSONObject extractJsonRpcBody(String rawBody) throws JSONException {
        if (rawBody == null || rawBody.trim().isEmpty()) {
            throw new JSONException("Empty MCP response body");
        }
        String trimmed = rawBody.trim();
        if (trimmed.startsWith("{")) {
            return new JSONObject(trimmed);
        }
        // Streamable HTTP SSE format: pick the last JSON-RPC data line with result or error
        JSONObject lastValid = null;
        for (String line : trimmed.split("\\r?\\n")) {
            String l = line.trim();
            if (l.startsWith("data:")) {
                String payload = l.substring(5).trim();
                if (payload.startsWith("{")) {
                    try {
                        JSONObject candidate = new JSONObject(payload);
                        lastValid = candidate;
                        if (candidate.has("result") || candidate.has("error")) {
                            return candidate;
                        }
                    } catch (JSONException ignored) {
                        // continue scanning SSE events
                    }
                }
            }
        }
        if (lastValid != null) {
            return lastValid;
        }
        throw new JSONException("No JSON-RPC object found in MCP response");
    }

    public static boolean inferReadOnly(String toolName, JSONObject annotations) {
        if (annotations != null && annotations.has("readOnlyHint")) {
            return annotations.optBoolean("readOnlyHint", false);
        }
        String lower = toolName == null ? "" : toolName.toLowerCase(Locale.US);
        String[] safePrefixes = new String[] {
                "get_", "list_", "read_", "check_", "status", "health",
                "search_", "fetch_", "describe_", "show_", "inspect_", "monitor_"
        };
        for (String p : safePrefixes) {
            if (lower.startsWith(p) || lower.contains("_" + p)) {
                return true;
            }
        }
        return false;
    }

    public static boolean shouldRequireConfirmation(ToolDef tool, String confirmMode) {
        if (AppPrefs.MCP_CONFIRM_AUTO.equals(confirmMode)) {
            return false;
        }
        if (AppPrefs.MCP_CONFIRM_ALWAYS.equals(confirmMode)) {
            return true;
        }
        // Default: confirm write/action tools, auto-run read-only status/monitoring tools
        return tool == null || !tool.readOnly;
    }

    private RpcResponse sendRpc(
            String endpointUrl,
            String bearerToken,
            String sessionId,
            String method,
            JSONObject params,
            int id,
            int readTimeoutMs,
            GeminiHttpClient.RequestHandle handle) {
        HttpURLConnection conn = null;
        try {
            if (handle != null && handle.isCancelled()) {
                return new RpcResponse(0, "", null, "Dibatalkan oleh pengguna.");
            }
            JSONObject req = new JSONObject();
            req.put("jsonrpc", "2.0");
            req.put("id", id);
            req.put("method", method);
            if (params != null) {
                req.put("params", params);
            }
            byte[] bytes = req.toString().getBytes(StandardCharsets.UTF_8);

            URL url = new URL(endpointUrl);
            conn = (HttpURLConnection) url.openConnection();
            if (handle != null) {
                handle.bindConnection(conn);
            }
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(readTimeoutMs);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(bytes.length);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json, text/event-stream");
            conn.setRequestProperty("User-Agent", "GeminiTV-MCP/1.3");
            if (bearerToken != null && !bearerToken.trim().isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + bearerToken.trim());
            }
            if (sessionId != null && !sessionId.trim().isEmpty()) {
                conn.setRequestProperty("Mcp-Session-Id", sessionId.trim());
            }

            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
                os.flush();
            }

            int code = conn.getResponseCode();
            String respSession = conn.getHeaderField("Mcp-Session-Id");
            String body = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());

            if (code == 401 || code == 403) {
                return new RpcResponse(code, respSession, null,
                        "MCP Server menolak token (HTTP " + code + "). Cek Bearer Token / Cloudflare Access.");
            }
            if (code < 200 || code >= 300) {
                return new RpcResponse(code, respSession, null,
                        "MCP Server error HTTP " + code + (body.trim().isEmpty() ? "" : ": " + trim(body, 100)));
            }
            JSONObject parsed = extractJsonRpcBody(body);
            if (parsed.has("error") && !parsed.isNull("error")) {
                JSONObject e = parsed.optJSONObject("error");
                String msg = e != null ? e.optString("message", "JSON-RPC error") : "JSON-RPC error";
                return new RpcResponse(code, respSession, parsed, "MCP Error: " + msg);
            }
            return new RpcResponse(code, respSession, parsed, null);
        } catch (SocketTimeoutException e) {
            return new RpcResponse(0, "", null, "Koneksi ke MCP Server timeout (" + (readTimeoutMs / 1000) + "d).");
        } catch (Exception e) {
            if (handle != null && handle.isCancelled()) {
                return new RpcResponse(0, "", null, "Dibatalkan oleh pengguna.");
            }
            return new RpcResponse(0, "", null, "Gagal terhubung ke MCP Server: " + e.getMessage());
        } finally {
            if (handle != null) {
                handle.clearConnection(conn);
            }
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private void sendNotificationQuietly(
            String endpointUrl,
            String bearerToken,
            String sessionId,
            String method) {
        HttpURLConnection conn = null;
        try {
            JSONObject req = new JSONObject();
            req.put("jsonrpc", "2.0");
            req.put("method", method);
            byte[] bytes = req.toString().getBytes(StandardCharsets.UTF_8);

            conn = (HttpURLConnection) new URL(endpointUrl).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(bytes.length);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json, text/event-stream");
            if (bearerToken != null && !bearerToken.trim().isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + bearerToken.trim());
            }
            if (sessionId != null && !sessionId.trim().isEmpty()) {
                conn.setRequestProperty("Mcp-Session-Id", sessionId.trim());
            }
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
                os.flush();
            }
            conn.getResponseCode();
        } catch (Exception ignored) {
            // Optional notification; ignore on stateless MCP gateways
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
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

    private static String trim(String s, int max) {
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() <= max ? t : t.substring(0, max - 3) + "...";
    }
}
