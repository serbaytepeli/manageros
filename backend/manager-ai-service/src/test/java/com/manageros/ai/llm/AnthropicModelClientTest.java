package com.manageros.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manageros.ai.config.AiServiceProperties;
import com.manageros.ai.error.AiServiceException;
import java.time.Duration;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Verifies the request the official SDK sends and how responses are interpreted, against a local mock server. */
class AnthropicModelClientTest {

    private MockWebServer server;
    private AnthropicModelClient client;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        AiServiceProperties.Anthropic cfg = new AiServiceProperties.Anthropic("test-key", "claude-opus-5-5", "medium",
                4000, Duration.ofSeconds(10), true);
        client = new AnthropicModelClient(AnthropicOkHttpClient.builder()
                .baseUrl(server.url("/").toString().replaceAll("/$", ""))
                .apiKey("test-key")
                .maxRetries(0)
                .build(), cfg);
    }

    @AfterEach
    void tearDown() throws Exception {
        server.shutdown();
    }

    private static String message(String stopReason, String text) {
        return """
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[{"type":"text","text":%s}],"stop_reason":"%s","stop_sequence":null,
                 "usage":{"input_tokens":120,"output_tokens":45}}""".formatted(new ObjectMapper().valueToTree(text).toString(), stopReason);
    }

    @Test
    void sendsStructuredOutputRequestAndParsesResponse() throws Exception {
        server.enqueue(new MockResponse().setHeader("Content-Type", "application/json")
                .setBody(message("end_turn", "{\"text\":\"Refined\"}")));

        ModelClient.Result result = client.completeJson("SYSTEM", "{\"text\":\"x\"}", "refined_text", OutputSchemas.refine());

        assertThat(result.json()).isEqualTo("{\"text\":\"Refined\"}");
        assertThat(result.inputTokens()).isEqualTo(120);
        assertThat(result.outputTokens()).isEqualTo(45);

        RecordedRequest req = server.takeRequest();
        assertThat(req.getPath()).isEqualTo("/v1/messages");
        // Depending on the API version the SDK sends the key as x-api-key or as a bearer token.
        assertThat("test-key".equals(req.getHeader("x-api-key")) || "Bearer test-key".equals(req.getHeader("Authorization"))).isTrue();
        assertThat(req.getHeader("anthropic-beta")).contains(AnthropicModelClient.FALLBACK_BETA);
        JsonNode body = mapper.readTree(req.getBody().readUtf8());
        assertThat(body.path("model").asText()).isEqualTo("claude-opus-5-5");
        assertThat(body.path("max_tokens").asInt()).isEqualTo(4000);
        assertThat(body.path("system").asText()).isEqualTo("SYSTEM");
        assertThat(body.path("output_config").path("effort").asText()).isEqualTo("medium");
        assertThat(body.path("output_config").path("format").path("type").asText()).isEqualTo("json_schema");
        assertThat(body.path("output_config").path("format").path("schema").path("additionalProperties").asBoolean(true)).isFalse();
        assertThat(body.path("fallbacks").asText()).isEqualTo("default");
        assertThat(body.has("thinking")).isFalse();
        assertThat(body.path("messages").get(0).path("role").asText()).isEqualTo("user");
    }

    @Test
    void refusalIsReportedAsDeclined() {
        server.enqueue(new MockResponse().setHeader("Content-Type", "application/json").setBody(message("refusal", "")));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo("ai-refused"));
    }

    @Test
    void truncatedOutputIsInvalid() {
        server.enqueue(new MockResponse().setHeader("Content-Type", "application/json").setBody(message("max_tokens", "{\"te")));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo("ai-invalid-output"));
    }

    @Test
    void providerErrorsAreMappedWithoutLeakingBodies() {
        server.enqueue(new MockResponse().setResponseCode(500).setHeader("Content-Type", "application/json")
                .setBody("{\"type\":\"error\",\"error\":{\"type\":\"api_error\",\"message\":\"secret details\"}}"));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> {
                    assertThat(((AiServiceException) e).code()).isEqualTo("ai-provider-unavailable");
                    assertThat(e.getMessage()).doesNotContain("secret details");
                });
    }

    @Test
    void rateLimitIsMapped() {
        server.enqueue(new MockResponse().setResponseCode(429).setHeader("Content-Type", "application/json")
                .setBody("{\"type\":\"error\",\"error\":{\"type\":\"rate_limit_error\",\"message\":\"slow down\"}}"));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo("ai-provider-rate-limited"));
    }

    @Test
    void missingApiKeyFailsFast() {
        assertThatThrownBy(() -> new AnthropicModelClient(new AiServiceProperties.Anthropic(null, null, null, 0, null, true)))
                .isInstanceOf(IllegalStateException.class);
    }
}
