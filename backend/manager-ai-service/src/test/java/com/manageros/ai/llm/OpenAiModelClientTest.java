package com.manageros.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

class OpenAiModelClientTest {

    private MockWebServer server;
    private OpenAiModelClient client;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        client = new OpenAiModelClient(new AiServiceProperties.OpenAi("sk-test", "gpt-test", null,
                server.url("/").toString().replaceAll("/$", ""), Duration.ofSeconds(5)), mapper);
    }

    @AfterEach
    void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    void sendsStrictJsonSchemaRequest() throws Exception {
        server.enqueue(new MockResponse().setHeader("Content-Type", "application/json").setBody("""
                {"choices":[{"message":{"role":"assistant","content":"{\\"text\\":\\"ok\\"}","refusal":null},"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":10,"completion_tokens":3}}"""));
        ModelClient.Result r = client.completeJson("SYS", "USER", "refined_text", OutputSchemas.refine());
        assertThat(r.json()).isEqualTo("{\"text\":\"ok\"}");
        assertThat(r.inputTokens()).isEqualTo(10);
        RecordedRequest req = server.takeRequest();
        assertThat(req.getHeader("Authorization")).isEqualTo("Bearer sk-test");
        JsonNode body = mapper.readTree(req.getBody().readUtf8());
        assertThat(body.path("response_format").path("json_schema").path("strict").asBoolean()).isTrue();
        assertThat(body.path("messages").get(0).path("role").asText()).isEqualTo("system");
    }

    @Test
    void refusalIsMapped() {
        server.enqueue(new MockResponse().setHeader("Content-Type", "application/json").setBody("""
                {"choices":[{"message":{"role":"assistant","content":null,"refusal":"no"},"finish_reason":"stop"}]}"""));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo("ai-refused"));
    }

    @Test
    void serverErrorIsMapped() {
        server.enqueue(new MockResponse().setResponseCode(503));
        assertThatThrownBy(() -> client.completeJson("S", "U", "x", OutputSchemas.refine()))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo("ai-provider-unavailable"));
    }
}
