package com.keluarga.geminitv;

import org.json.JSONObject;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class McpClientTest {

    @Test
    public void validatesHttpsOnlyMcpEndpointUrls() {
        assertTrue(McpClient.isValidEndpointUrl("https://mcp.example.com/mcp/"));
        assertEquals("https://mcp.example.com/mcp", McpClient.normalizeUrl("  https://mcp.example.com/mcp/// "));
        assertFalse(McpClient.isValidEndpointUrl("http://insecure.local/mcp"));
        assertFalse(McpClient.isValidEndpointUrl(""));
    }

    @Test
    public void parsesBothDirectJsonAndStreamableHttpSseResponses() throws Exception {
        String sse = "event: message\n"
                + "data: {\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":["
                + "  {\"name\":\"get_server_health\",\"description\":\"Cek CPU/RAM server\",\"inputSchema\":{\"type\":\"object\",\"properties\":{}}},"
                + "  {\"name\":\"wake_pc\",\"description\":\"Wake-on-LAN desktop\",\"annotations\":{\"readOnlyHint\":false}}"
                + "]}}\n\n";

        JSONObject rpc = McpClient.extractJsonRpcBody(sse);
        List<McpClient.ToolDef> tools = McpClient.parseToolsList(rpc);
        assertEquals(2, tools.size());
        assertEquals("get_server_health", tools.get(0).name);
        assertTrue(tools.get(0).readOnly);
        assertEquals("wake_pc", tools.get(1).name);
        assertFalse(tools.get(1).readOnly);

        // Confirmation policy check
        assertFalse(McpClient.shouldRequireConfirmation(tools.get(0), AppPrefs.MCP_CONFIRM_WRITE_ONLY));
        assertTrue(McpClient.shouldRequireConfirmation(tools.get(1), AppPrefs.MCP_CONFIRM_WRITE_ONLY));
        assertTrue(McpClient.shouldRequireConfirmation(tools.get(0), AppPrefs.MCP_CONFIRM_ALWAYS));
        assertFalse(McpClient.shouldRequireConfirmation(tools.get(1), AppPrefs.MCP_CONFIRM_AUTO));
    }

    @Test
    public void parsesMcpToolCallTextAndErrorResults() throws Exception {
        JSONObject okRpc = new JSONObject(
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"CPU 12%, RAM 38%, WAN LAN OK\"}]}}");
        McpClient.CallResult ok = McpClient.parseToolCallResult(okRpc);
        assertTrue(ok.ok);
        assertEquals("CPU 12%, RAM 38%, WAN LAN OK", ok.outputText);

        JSONObject errRpc = new JSONObject(
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"result\":{\"isError\":true,\"content\":[{\"type\":\"text\",\"text\":\"Host offline\"}]}}");
        McpClient.CallResult err = McpClient.parseToolCallResult(errRpc);
        assertFalse(err.ok);
        assertEquals("Host offline", err.errorMessage);
    }

    @Test
    public void serializesAndParsesFunctionCallsForBothOpenAiResponsesAndGemini() throws Exception {
        McpClient.ToolDef tool = new McpClient.ToolDef(
                "get_server_health", "Cek kondisi server", null, true);

        // OpenAI Responses API payload & function_call output
        JSONObject oaiPayload = OpenAiResponsesProtocol.buildCreateResponsePayload(
                "deepseek-v4.1-flash-hmx", "Cek status server", GeminiProtocol.STYLE_DETAILED,
                Collections.singletonList(tool));
        assertEquals(1, oaiPayload.getJSONArray("tools").length());
        assertEquals("get_server_health", oaiPayload.getJSONArray("tools").getJSONObject(0).getString("name"));

        String oaiFnResp = "{\"id\":\"resp_fc\",\"status\":\"completed\",\"output\":["
                + "{\"type\":\"function_call\",\"call_id\":\"call_1\",\"name\":\"get_server_health\",\"arguments\":\"{\\\"host\\\":\\\"main\\\"}\"}"
                + "]}";
        OpenAiResponsesProtocol.ParsedResponse parsedOai = OpenAiResponsesProtocol.parseResponse(oaiFnResp);
        assertEquals(1, parsedOai.functionCalls.size());
        assertEquals("get_server_health", parsedOai.functionCalls.get(0).name);
        assertEquals("main", parsedOai.functionCalls.get(0).arguments.getString("host"));

        // Gemini Interactions API v1 payload & function_call step
        JSONObject gemPayload = GeminiProtocol.buildCreateInteractionPayload(
                "gemini-4-hydrogen", "Cek status server", GeminiProtocol.STYLE_DETAILED, null,
                Collections.singletonList(tool));
        assertEquals(1, gemPayload.getJSONArray("tools").length());

        String gemFnResp = "{\"id\":\"v1_fc\",\"status\":\"requires_action\",\"steps\":["
                + "{\"type\":\"function_call\",\"id\":\"fc_1\",\"name\":\"get_server_health\",\"arguments\":{\"host\":\"main\"}}"
                + "]}";
        GeminiProtocol.ParsedInteraction parsedGem = GeminiProtocol.parseInteractionResponse(gemFnResp);
        assertEquals(1, parsedGem.functionCalls.size());
        assertEquals("get_server_health", parsedGem.functionCalls.get(0).name);
        assertEquals("main", parsedGem.functionCalls.get(0).arguments.getString("host"));
    }

    @Test
    public void parsesOpenAiResponsesSseStreamAndSupportsCancelHandle() throws Exception {
        String sseStream = ": x-omniroute-model: deepseek-v4.1-flash-hmx\n\n"
                + "event: response.output_text.delta\n"
                + "data: {\"type\":\"response.output_text.delta\",\"delta\":\"Halo \"}\n\n"
                + "event: response.output_text.delta\n"
                + "data: {\"type\":\"response.output_text.delta\",\"delta\":\"Farhan!\"}\n\n"
                + "event: response.completed\n"
                + "data: {\"type\":\"response.completed\",\"response\":{\"id\":\"resp_sse_1\",\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"Halo Farhan!\"}]}]}}\n\n"
                + "data: [DONE]\n";

        List<String> streamSnapshots = new ArrayList<>();
        GeminiHttpClient.ProgressListener listener = new GeminiHttpClient.ProgressListener() {
            @Override
            public void onStatusUpdate(String statusMessage) {}

            @Override
            public void onStreamText(String partialDisplayText) {
                streamSnapshots.add(partialDisplayText);
            }
        };

        GeminiHttpClient.RequestHandle handle = new GeminiHttpClient.RequestHandle();
        GeminiHttpClient.SseParseOutcome out = GeminiHttpClient.parseOpenAiSseStream(
                new BufferedReader(new StringReader(sseStream)), listener, handle);

        assertEquals("Halo Farhan!", out.accumulatedText);
        assertTrue(out.completedJson.contains("resp_sse_1"));
        assertFalse(streamSnapshots.isEmpty());
        assertEquals("Halo Farhan!", streamSnapshots.get(streamSnapshots.size() - 1));

        // Verify RequestHandle.cancel() halts parsing immediately
        GeminiHttpClient.RequestHandle cancelledHandle = new GeminiHttpClient.RequestHandle();
        cancelledHandle.cancel();
        assertTrue(cancelledHandle.isCancelled());
        GeminiHttpClient.SseParseOutcome stopped = GeminiHttpClient.parseOpenAiSseStream(
                new BufferedReader(new StringReader(sseStream)), null, cancelledHandle);
        assertEquals("", stopped.accumulatedText);
    }

    @Test
    public void parsesGeminiInteractionsSseStream() throws Exception {
        String geminiSse = "event: step.delta\n"
                + "data: {\"event_type\":\"step.delta\",\"delta\":{\"type\":\"text\",\"text\":\"Server \"}}\n\n"
                + "event: step.delta\n"
                + "data: {\"event_type\":\"step.delta\",\"delta\":{\"type\":\"text\",\"text\":\"sehat.\"}}\n\n"
                + "event: interaction.completed\n"
                + "data: {\"event_type\":\"interaction.completed\",\"interaction\":{\"id\":\"v1_sse_9\",\"status\":\"completed\",\"outputs\":[{\"type\":\"text\",\"text\":\"Server sehat.\"}]}}\n\n";

        GeminiHttpClient.SseParseOutcome out = GeminiHttpClient.parseGeminiSseStream(
                new BufferedReader(new StringReader(geminiSse)), null, new GeminiHttpClient.RequestHandle());

        assertEquals("Server sehat.", out.accumulatedText);
        assertTrue(out.completedJson.contains("v1_sse_9"));
    }

    @Test
    public void verifiesV13TimeoutsToolNamesAndAlternateModelSwitch() {
        assertEquals(60_000, McpClient.CALL_READ_TIMEOUT_MS);
        assertEquals(4, GeminiHttpClient.MAX_MCP_TOOL_ROUNDS);
        assertEquals("oc_agent_run", GeminiHttpClient.shortToolDisplayName("server-gateway-oc_agent_run"));
        assertEquals("sys_info", GeminiHttpClient.shortToolDisplayName("server-gateway-sys_info"));

        assertEquals("gpt-6-luna",
                GeminiModels.suggestAlternateModel("deepseek-v4.1-flash-hmx", true, true).id);
        assertEquals("gemini-4-hydrogen",
                GeminiModels.suggestAlternateModel("gpt-6-luna", true, true).id);
        assertEquals("deepseek-v4.1-flash-hmx",
                GeminiModels.suggestAlternateModel("gemini-4-hydrogen", true, true).id);
        assertEquals("gemini-3.8-flash",
                GeminiModels.suggestAlternateModel("gemini-4-hydrogen", false, true).id);
    }
}
