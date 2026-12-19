package com.keluarga.geminitv;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeminiProtocolTest {

    @After
    public void resetDynamicModels() {
        GeminiModels.setDynamicHashmicroModelIds(Collections.emptyList());
    }

    @Test
    public void catalogIncludesHashmicroAltAndFreeTierGeminiWithoutPaidGeminiModels() {
        assertEquals("deepseek-v4.1-flash-hmx", GeminiModels.DEFAULT_MODEL_ID);
        assertEquals("gemini-3.5-flash-lite", GeminiModels.GEMINI_FALLBACK_MODEL_ID);
        assertEquals(7, GeminiModels.allGeminiFreeTier().size());
        assertTrue(GeminiModels.all().size() >= 12);

        for (GeminiModels.ModelInfo m : GeminiModels.all()) {
            assertFalse("Paid-only Gemini model must not appear",
                    m.id.equals("gemini-4-neon") || m.id.equals("gemini-4-carbon"));
        }
        assertEquals(GeminiModels.Provider.HASHMICRO_ALT, GeminiModels.providerOf("gpt-6-luna"));
        assertEquals(GeminiModels.Provider.GEMINI, GeminiModels.providerOf("gemini-4-hydrogen"));
    }

    @Test
    public void dynamicHashmicroModelSyncParsesAndMergesLiveModelIds() {
        String sampleModelsJson = "{\"data\":[{\"id\":\"gpt-6-luna\"},{\"id\":\"deepseek-v4.1-flash-hmx\"},{\"id\":\"custom-next-9.0\"}]}";
        List<String> parsed = GeminiModels.parseDynamicModelListJson(sampleModelsJson);
        assertEquals(Arrays.asList("gpt-6-luna", "deepseek-v4.1-flash-hmx", "custom-next-9.0"), parsed);

        GeminiModels.setDynamicHashmicroModelIds(parsed);
        GeminiModels.ModelInfo custom = GeminiModels.findById("custom-next-9.0");
        assertEquals("custom-next-9.0", custom.id);
        assertEquals(GeminiModels.Provider.HASHMICRO_ALT, custom.provider);

        String roundTrip = GeminiModels.serializeIdList(parsed);
        assertEquals(parsed, GeminiModels.deserializeIdList(roundTrip));
    }

    @Test
    public void openAiResponsesProtocolBuildsLongerPayloadAndParsesBothOutputFormats() throws Exception {
        JSONObject pDetailed = OpenAiResponsesProtocol.buildCreateResponsePayload(
                "deepseek-v4.1-flash-hmx", "Jelaskan sejarah internet", GeminiProtocol.STYLE_DETAILED);
        assertEquals("deepseek-v4.1-flash-hmx", pDetailed.getString("model"));
        assertEquals(1800, pDetailed.getInt("max_output_tokens"));

        JSONObject pDeep = OpenAiResponsesProtocol.buildCreateResponsePayload(
                "gpt-6-luna", "Jelaskan AI", GeminiProtocol.STYLE_DEEP);
        assertEquals(2800, pDeep.getInt("max_output_tokens"));

        // Case 1: top-level output_text present
        String resp1 = "{\"id\":\"resp_1\",\"status\":\"completed\",\"model\":\"gpt-6-luna\","
                + "\"output_text\":\"**Poin 1:** Jawaban lengkap.\"}";
        OpenAiResponsesProtocol.ParsedResponse r1 = OpenAiResponsesProtocol.parseResponse(resp1);
        assertEquals("resp_1", r1.responseId);
        assertEquals("Poin 1: Jawaban lengkap.", r1.displayText);

        // Case 2: reasoning item + message output array without top-level output_text
        String resp2 = "{\"id\":\"resp_2\",\"status\":\"completed\",\"model\":\"deepseek-v4.1-flash\","
                + "\"output\":["
                + "  {\"type\":\"reasoning\",\"summary\":[{\"type\":\"summary_text\",\"text\":\"internal thought\"}]},"
                + "  {\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"## Hasil\\n1. Pertama.\"}]}"
                + "]}";
        OpenAiResponsesProtocol.ParsedResponse r2 = OpenAiResponsesProtocol.parseResponse(resp2);
        assertFalse(r2.displayText.contains("internal thought"));
        assertTrue(r2.displayText.contains("1. Pertama."));
    }

    @Test
    public void openAiResponsesErrorsClassifyGatewayExhaustionAsFallbackEligible() {
        GeminiProtocol.ParsedError comboErr = OpenAiResponsesProtocol.parseError(
                503, "{\"error\":{\"code\":\"ALL_ACCOUNTS_INACTIVE\",\"class\":\"combo_exhausted\",\"message\":\"busy\"}}");
        assertTrue(comboErr.retryableWithFallback);

        GeminiProtocol.ParsedError notAllowed = OpenAiResponsesProtocol.parseError(
                400, "{\"error\":{\"code\":\"model_not_supported\",\"message\":\"Your API key isn't allowed\"}}");
        assertFalse(notAllowed.retryableWithFallback);
        assertTrue(notAllowed.userMessage.contains("Sinkron Model"));
    }

    @Test
    public void payloadIncludesLowThinkingOnlyForSupportedGeminiModels() throws Exception {
        JSONObject h4 = GeminiProtocol.buildCreateInteractionPayload(
                "gemini-4-hydrogen", "Halo", GeminiProtocol.STYLE_CONCISE, "v1_prev_123");
        assertEquals("gemini-4-hydrogen", h4.getString("model"));
        assertEquals("v1_prev_123", h4.getString("previous_interaction_id"));
        assertEquals("low", h4.getJSONObject("generation_config").getString("thinking_level"));
        assertEquals(650, h4.getJSONObject("generation_config").getInt("max_output_tokens"));

        JSONObject lite = GeminiProtocol.buildCreateInteractionPayload(
                "gemini-3.5-flash-lite", "Halo", GeminiProtocol.STYLE_DETAILED, null);
        assertFalse(lite.has("previous_interaction_id"));
        assertFalse(lite.getJSONObject("generation_config").has("thinking_level"));
        assertEquals(1400, lite.getJSONObject("generation_config").getInt("max_output_tokens"));

        JSONObject gemma = GeminiProtocol.buildCreateInteractionPayload(
                "gemma-4-31b-it", "Halo", GeminiProtocol.STYLE_DEEP, "");
        assertFalse(gemma.getJSONObject("generation_config").has("thinking_level"));
        assertEquals(2200, gemma.getJSONObject("generation_config").getInt("max_output_tokens"));
    }

    @Test
    public void parsesTrailingModelOutputStepsAndCleansMarkdownForTvAndTts() throws Exception {
        String sample = "{"
                + "\"id\":\"v1_abc123\","
                + "\"status\":\"completed\","
                + "\"steps\":["
                + "  {\"type\":\"thought\",\"content\":[{\"type\":\"text\",\"text\":\"internal thinking\"}]},"
                + "  {\"type\":\"model_output\",\"content\":["
                + "    {\"type\":\"text\",\"text\":\"## **Wedang Jahe**\\n* Geprek `2 ruas` jahe.\\n* Rebus 10 menit.\"}"
                + "  ]}"
                + "]}";
        GeminiProtocol.ParsedInteraction parsed = GeminiProtocol.parseInteractionResponse(sample);
        assertEquals("v1_abc123", parsed.interactionId);
        assertEquals("completed", parsed.status);
        assertFalse(parsed.displayText.contains("**"));
        assertFalse(parsed.displayText.contains("##"));
        assertFalse(parsed.displayText.contains("`"));
        assertTrue(parsed.displayText.contains("Wedang Jahe"));
        assertTrue(parsed.displayText.contains("• Geprek 2 ruas jahe."));

        String tts = GeminiProtocol.cleanForTts(parsed.displayText);
        assertFalse(tts.contains("•"));
        assertFalse(tts.contains("\n"));
    }

    @Test
    public void classifiesGeminiErrorsForFallbackAndStaleInteraction() {
        GeminiProtocol.ParsedError busy = GeminiProtocol.parseApiError(
                503, "{\"error\":{\"code\":\"service_unavailable\",\"message\":\"high demand\"}}");
        assertTrue(busy.retryableWithFallback);
        assertFalse(busy.staleInteractionError);

        GeminiProtocol.ParsedError auth = GeminiProtocol.parseApiError(
                401, "{\"error\":{\"code\":\"UNAUTHENTICATED\",\"message\":\"API key not valid\"}}");
        assertFalse(auth.retryableWithFallback);
        assertTrue(auth.userMessage.contains("Kunci API"));

        GeminiProtocol.ParsedError stale = GeminiProtocol.parseApiError(
                404, "{\"error\":{\"code\":\"NOT_FOUND\",\"message\":\"previous_interaction_id not found\"}}");
        assertTrue(stale.staleInteractionError);
    }

    @Test
    public void reusesPreviousInteractionOnlyWithin20HoursAndSameModel() {
        long now = 1_700_000_000_000L;
        assertTrue(GeminiProtocol.canReusePreviousInteraction(
                "v1_1", "gemini-4-hydrogen", "gemini-4-hydrogen", now - 3_600_000L, now));
        assertFalse(GeminiProtocol.canReusePreviousInteraction(
                "v1_1", "gemini-4-hydrogen", "gemini-3.5-flash-lite", now - 3_600_000L, now));
        assertFalse(GeminiProtocol.canReusePreviousInteraction(
                "v1_1", "gemini-4-hydrogen", "gemini-4-hydrogen", now - (21L * 3_600_000L), now));
    }

    @Test
    public void masksBothAuthorizationAndHashmicroKeysSafely() {
        String authMasked = AppPrefs.maskApiKey("AQ.DummyTestAuthKey1234567890abcdefghijk_TEST9876");
        assertTrue(authMasked.startsWith("AQ.Dum"));
        assertTrue(authMasked.endsWith("9876"));
        assertFalse(authMasked.contains("TestAuth"));

        String hmMasked = AppPrefs.maskApiKey("sk-dummy00000000-111111-abcd1234");
        assertTrue(hmMasked.startsWith("sk-dum"));
        assertTrue(hmMasked.endsWith("1234"));
        assertFalse(hmMasked.contains("000000"));

        String emptyMasked = AppPrefs.maskApiKey("");
        assertTrue(emptyMasked.contains("Belum diatur"));
    }
}
