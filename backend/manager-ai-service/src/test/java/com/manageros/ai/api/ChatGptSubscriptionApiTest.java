package com.manageros.ai.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.manageros.ai.security.RequestSignatureVerifier;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The chatgpt_subscription provider end to end: signed per-request credential → Responses API stream. */
@SpringBootTest(properties = {
        "manageros.ai.internal-secret=test-internal-secret-0123456789abcdef-xyz",
        "manageros.ai.provider=chatgpt_subscription"})
@AutoConfigureMockMvc
class ChatGptSubscriptionApiTest {

    private static final String SECRET = "test-internal-secret-0123456789abcdef-xyz";
    private static final String REFINE = "{\"text\":\"Bu iş kötü.\",\"instruction\":\"MORE_PROFESSIONAL\",\"language\":\"tr\"}";
    static final MockWebServer OPENAI = new MockWebServer();

    static {
        try {
            OPENAI.start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("manageros.ai.chatgpt.base-url", () -> OPENAI.url("/").toString());
    }

    @AfterAll
    static void stop() throws IOException {
        OPENAI.shutdown();
    }

    @Autowired
    MockMvc mvc;

    private MockHttpServletRequestBuilder signed(String body, String token, String model, String sentToken) {
        long ts = Instant.now().getEpochSecond();
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String sig = RequestSignatureVerifier.sign(SECRET, ts, "POST", "/internal/v1/refine", bytes, token, model);
        MockHttpServletRequestBuilder b = post("/internal/v1/refine").contentType(MediaType.APPLICATION_JSON).content(bytes)
                .header(RequestSignatureVerifier.TIMESTAMP_HEADER, String.valueOf(ts))
                .header(RequestSignatureVerifier.SIGNATURE_HEADER, sig);
        if (sentToken != null) {
            b = b.header(RequestSignatureVerifier.SUBSCRIPTION_TOKEN_HEADER, sentToken)
                    .header(RequestSignatureVerifier.SUBSCRIPTION_MODEL_HEADER, model);
        }
        return b;
    }

    @Test
    void infoDescribesPlanProviderAsExternalAndReal() throws Exception {
        long ts = Instant.now().getEpochSecond();
        String sig = RequestSignatureVerifier.sign(SECRET, ts, "GET", "/internal/v1/info", new byte[0]);
        mvc.perform(get("/internal/v1/info").header(RequestSignatureVerifier.TIMESTAMP_HEADER, String.valueOf(ts))
                        .header(RequestSignatureVerifier.SIGNATURE_HEADER, sig))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("chatgpt_subscription"))
                .andExpect(jsonPath("$.external").value(true))
                .andExpect(jsonPath("$.simulated").value(false));
    }

    @Test
    void forwardsTheCallersOwnTokenAndModel() throws Exception {
        OPENAI.enqueue(new MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                sse(
                        "{\"type\":\"response.output_text.delta\",\"delta\":\"{\\\"text\\\":\\\"Bu konuda iyileştirme alanı var.\\\"}\"}",
                        "{\"type\":\"response.completed\",\"response\":{\"usage\":{\"input_tokens\":5,\"output_tokens\":7}}}")));
        mvc.perform(signed(REFINE, "user-a-token", "gpt-plan-a", "user-a-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Bu konuda iyileştirme alanı var."))
                .andExpect(jsonPath("$.usage.provider").value("chatgpt_subscription"))
                .andExpect(jsonPath("$.usage.model").value("gpt-plan-a"))
                .andExpect(jsonPath("$.usage.estimatedCostUsd").doesNotExist());
        RecordedRequest req = OPENAI.takeRequest();
        assertThat(req.getHeader("Authorization")).isEqualTo("Bearer user-a-token");
    }

    @Test
    void swappedTokenBreaksTheSignature() throws Exception {
        int before = OPENAI.getRequestCount();
        mvc.perform(signed(REFINE, "user-a-token", "gpt-plan-a", "user-b-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid-signature"));
        assertThat(OPENAI.getRequestCount()).isEqualTo(before);
    }

    @Test
    void requestWithoutCredentialIsNotConnected() throws Exception {
        int before = OPENAI.getRequestCount();
        mvc.perform(signed(REFINE, null, null, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("chatgpt-not-connected"));
        assertThat(OPENAI.getRequestCount()).isEqualTo(before);
    }

    static String sse(String... events) {
        StringBuilder sb = new StringBuilder();
        for (String e : events) {
            sb.append("data: ").append(e).append("\n\n");
        }
        return sb.toString();
    }
}
