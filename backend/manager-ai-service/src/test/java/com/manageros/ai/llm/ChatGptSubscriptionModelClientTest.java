package com.manageros.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.manageros.ai.config.AiServiceProperties;
import com.manageros.ai.error.AiServiceException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class ChatGptSubscriptionModelClientTest {

    private static final String TOKEN = "test-access-token-not-real";

    private MockWebServer server;
    private ChatGptSubscriptionModelClient client;
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicReference<SubscriptionCredential> credential =
            new AtomicReference<>(new SubscriptionCredential(TOKEN, "gpt-test-plan"));

    @BeforeEach
    void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        client = new ChatGptSubscriptionModelClient(new AiServiceProperties.ChatGpt(
                server.url("/").toString(), Duration.ofSeconds(5)), mapper, credential::get);
    }

    @AfterEach
    void tearDown() throws Exception {
        server.shutdown();
    }

    static String sse(String... events) {
        StringBuilder sb = new StringBuilder();
        for (String e : events) {
            String type = e.replaceAll("(?s).*\"type\":\"([^\"]+)\".*", "$1");
            sb.append("event: ").append(type).append('\n').append("data: ").append(e).append("\n\n");
        }
        return sb.toString();
    }

    private static MockResponse stream(String body) {
        return new MockResponse().setHeader("Content-Type", "text/event-stream").setHeader("x-request-id", "req_test")
                .setBody(body);
    }

    @Test
    void streamsResponsesApiWithStoreFalseAndOwnToken() throws Exception {
        server.enqueue(stream(sse(
                "{\"type\":\"response.created\",\"response\":{\"id\":\"resp_1\"}}",
                "{\"type\":\"response.output_text.delta\",\"delta\":\"{\\\"text\\\":\"}",
                "{\"type\":\"response.output_text.delta\",\"delta\":\"\\\"merhaba\\\"}\"}",
                "{\"type\":\"response.completed\",\"response\":{\"usage\":{\"input_tokens\":12,\"output_tokens\":4}}}")));
        ModelClient.Result r = client.completeJson("SYS", "USER", "refined_text", OutputSchemas.refine());
        assertThat(r.json()).isEqualTo("{\"text\":\"merhaba\"}");
        assertThat(r.inputTokens()).isEqualTo(12);
        assertThat(r.outputTokens()).isEqualTo(4);

        RecordedRequest req = server.takeRequest();
        assertThat(req.getPath()).isEqualTo("/v1/responses");
        assertThat(req.getHeader("Authorization")).isEqualTo("Bearer " + TOKEN);
        JsonNode body = mapper.readTree(req.getBody().readUtf8());
        assertThat(body.path("store").asBoolean(true)).isFalse();
        assertThat(body.path("stream").asBoolean()).isTrue();
        assertThat(body.path("model").asString()).isEqualTo("gpt-test-plan");
        assertThat(body.path("instructions").asString()).startsWith("SYS");
        assertThat(body.path("input").isArray()).isTrue();
        assertThat(body.path("input").get(0).path("role").asString()).isEqualTo("user");
        assertThat(body.path("text").path("format").path("type").asString()).isEqualTo("json_schema");
        // Fields the plan flow rejects are never sent.
        for (String field : new String[] {"temperature", "max_output_tokens", "metadata", "user", "previous_response_id",
                "top_p", "truncation", "safety_identifier"}) {
            assertThat(body.has(field)).as(field).isFalse();
        }
        assertThat(client.billedPerToken()).isFalse();
    }

    @Test
    void missingCredentialIsNotConnectedAndNeverCallsOpenAi() {
        credential.set(null);
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo(SubscriptionErrors.NOT_CONNECTED));
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void usageLimitBeforeStreamIsReported() {
        server.enqueue(new MockResponse().setResponseCode(429).setHeader("Content-Type", "application/json")
                .setHeader("x-request-id", "req_test")
                .setBody("{\"error\":{\"code\":\"subscription_sharing_usage_limit_exceeded\",\"message\":\"limit\"}}"));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> {
                    AiServiceException ex = (AiServiceException) e;
                    assertThat(ex.code()).isEqualTo(SubscriptionErrors.USAGE_LIMIT);
                    assertThat(ex.status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(ex.getMessage()).contains("req_test").doesNotContain(TOKEN);
                });
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    @Test
    void usageLimitInsideStreamIsReported() {
        server.enqueue(stream(sse(
                "{\"type\":\"response.output_text.delta\",\"delta\":\"{\"}",
                "{\"type\":\"response.failed\",\"response\":{\"error\":{\"code\":\"subscription_sharing_usage_limit_exceeded\"}}}")));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo(SubscriptionErrors.USAGE_LIMIT));
    }

    @Test
    void notEligibleAccountIsReported() {
        server.enqueue(new MockResponse().setResponseCode(403).setHeader("Content-Type", "application/json")
                .setBody("{\"error\":{\"code\":\"subscription_sharing_user_not_eligible\"}}"));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo(SubscriptionErrors.NOT_ELIGIBLE));
    }

    @Test
    void unauthorizedRequiresReauthentication() {
        server.enqueue(new MockResponse().setResponseCode(401).setBody("{\"detail\":\"Unauthorized\"}"));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo(SubscriptionErrors.REAUTH_REQUIRED));
    }

    @Test
    void routingUnavailableIsTemporary() {
        server.enqueue(new MockResponse().setResponseCode(503).setBody("{\"detail\":\"unavailable\"}"));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo(SubscriptionErrors.UNAVAILABLE));
    }

    @Test
    void streamWithoutCompletedEventIsAFailure() {
        server.enqueue(stream(sse("{\"type\":\"response.output_text.delta\",\"delta\":\"{\\\"text\\\":\\\"x\\\"}\"}")));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo(SubscriptionErrors.INTERRUPTED));
    }

    @Test
    void droppedConnectionIsAFailure() {
        server.enqueue(stream(sse("{\"type\":\"response.output_text.delta\",\"delta\":\"{\"}"))
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> assertThat(((AiServiceException) e).code())
                        .isIn(SubscriptionErrors.INTERRUPTED, "ai-provider-unavailable"));
    }

    @Test
    void incompleteResponseIsInvalidOutput() {
        server.enqueue(stream(sse(
                "{\"type\":\"response.incomplete\",\"response\":{\"incomplete_details\":{\"reason\":\"max_output_tokens\"}}}")));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo("ai-invalid-output"));
    }

    @Test
    void errorEventIsMapped() {
        server.enqueue(stream(sse("{\"type\":\"error\",\"code\":\"subscription_sharing_usage_unavailable\",\"message\":\"x\"}")));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo(SubscriptionErrors.UNAVAILABLE));
    }

    @Test
    void rejectedStructuredOutputFallsBackToSchemaInInstructions() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(400).setHeader("Content-Type", "application/json")
                .setBody("{\"error\":{\"code\":\"subscription_sharing_unsupported_capability\",\"param\":\"text.format\"}}"));
        server.enqueue(stream(sse(
                "{\"type\":\"response.output_text.delta\",\"delta\":\"```json\\n{\\\"text\\\":\\\"ok\\\"}\\n```\"}",
                "{\"type\":\"response.completed\",\"response\":{}}")));
        ModelClient.Result r = client.completeJson("S", "U", "refined_text", OutputSchemas.refine());
        assertThat(r.json()).isEqualTo("{\"text\":\"ok\"}");
        server.takeRequest();
        JsonNode second = mapper.readTree(server.takeRequest().getBody().readUtf8());
        assertThat(second.has("text")).isFalse();
        assertThat(second.path("instructions").asString()).contains("refined_text");
    }

    @Test
    void otherUnsupportedCapabilityIsNotRetried() {
        server.enqueue(new MockResponse().setResponseCode(400).setHeader("Content-Type", "application/json")
                .setBody("{\"error\":{\"code\":\"subscription_sharing_unsupported_capability\",\"param\":\"model\"}}"));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo(SubscriptionErrors.UNSUPPORTED));
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    @Test
    void refusalIsMapped() {
        server.enqueue(stream(sse(
                "{\"type\":\"response.refusal.delta\",\"delta\":\"no\"}",
                "{\"type\":\"response.completed\",\"response\":{}}")));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo("ai-refused"));
    }

    @Test
    void credentialToStringNeverShowsTheToken() {
        assertThat(new SubscriptionCredential(TOKEN, "m").toString()).doesNotContain(TOKEN);
    }
}
