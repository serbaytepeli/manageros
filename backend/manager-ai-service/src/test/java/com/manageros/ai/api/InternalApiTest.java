package com.manageros.ai.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manageros.ai.security.RequestSignatureVerifier;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = {
        "manageros.ai.internal-secret=test-internal-secret-0123456789abcdef-xyz",
        "manageros.ai.provider=deterministic",
        "manageros.ai.speech-provider=simulated"})
@AutoConfigureMockMvc
class InternalApiTest {

    private static final String SECRET = "test-internal-secret-0123456789abcdef-xyz";

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper mapper;

    private MockHttpServletRequestBuilder signed(String method, String path, String body, long ts, String secret) {
        byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        String sig = RequestSignatureVerifier.sign(secret, ts, method, path, bytes);
        MockHttpServletRequestBuilder b = "GET".equals(method) ? get(path) : post(path).contentType(MediaType.APPLICATION_JSON).content(bytes);
        return b.header(RequestSignatureVerifier.TIMESTAMP_HEADER, String.valueOf(ts))
                .header(RequestSignatureVerifier.SIGNATURE_HEADER, sig);
    }

    private MockHttpServletRequestBuilder signed(String method, String path, String body) {
        return signed(method, path, body, Instant.now().getEpochSecond(), SECRET);
    }

    @Test
    void unsignedRequestsAreRejected() throws Exception {
        mvc.perform(get("/internal/v1/info"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid-signature"));
    }

    @Test
    void wrongSecretIsRejected() throws Exception {
        mvc.perform(signed("GET", "/internal/v1/info", null, Instant.now().getEpochSecond(), "another-secret-0123456789abcdef-000"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void staleTimestampIsRejected() throws Exception {
        mvc.perform(signed("GET", "/internal/v1/info", null, Instant.now().minusSeconds(3600).getEpochSecond(), SECRET))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tamperedBodyIsRejected() throws Exception {
        String body = "{\"text\":\"a\",\"instruction\":\"MORE_CONCISE\",\"language\":\"tr\"}";
        long ts = Instant.now().getEpochSecond();
        String sig = RequestSignatureVerifier.sign(SECRET, ts, "POST", "/internal/v1/refine", body.getBytes(StandardCharsets.UTF_8));
        mvc.perform(post("/internal/v1/refine").contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("\"a\"", "\"b\""))
                        .header(RequestSignatureVerifier.TIMESTAMP_HEADER, String.valueOf(ts))
                        .header(RequestSignatureVerifier.SIGNATURE_HEADER, sig))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void infoDescribesDeterministicProvider() throws Exception {
        mvc.perform(signed("GET", "/internal/v1/info", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("deterministic"))
                .andExpect(jsonPath("$.simulated").value(true))
                .andExpect(jsonPath("$.external").value(false))
                .andExpect(jsonPath("$.speechSimulated").value(true));
    }

    @Test
    void captureExtractEndToEnd() throws Exception {
        String body = """
                {"language":"tr","today":"2026-03-11","timeZone":"Europe/Istanbul",
                 "text":"EMPLOYEE_A sunumu çok iyi anlattı. Yarın bütçeyi kontrol et.",
                 "team":[{"alias":"EMPLOYEE_A","role":"DEVELOPER","seniority":"SENIOR"}],
                 "competencies":[{"key":"K1","label":"İletişim","role":null}],"agendaCategories":[]}""";
        String json = mvc.perform(signed("POST", "/internal/v1/capture/extract", body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.records.length()").value(2))
                .andExpect(jsonPath("$.records[0].type").value("OBSERVATION"))
                .andExpect(jsonPath("$.records[1].dueDate").value("2026-03-12"))
                .andExpect(jsonPath("$.usage.simulated").value(true))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(mapper.readTree(json).path("promptVersion").asText()).isEqualTo("deterministic@v1");
    }

    @Test
    void reportGenerateEndToEnd() throws Exception {
        String body = """
                {"reportType":"STRATEGY_ANALYSIS","variant":"ROADMAP_BUILDER","language":"en",
                 "context":{"idea":{"ref":"S1","title":"Self-service reporting","status":"IDEA","timeHorizon":"ONE_YEAR"},"timeHorizon":"ONE_YEAR"}}""";
        String json = mvc.perform(signed("POST", "/internal/v1/reports/generate", body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode r = mapper.readTree(json);
        assertThat(r.path("sections")).hasSize(4);
        assertThat(r.path("references").get(0).asText()).isEqualTo("S1");
    }

    @Test
    void invalidVariantIsRejected() throws Exception {
        String body = """
                {"reportType":"ANNUAL_REVIEW","variant":"EMAIL_DRAFT","language":"tr","context":{}}""";
        mvc.perform(signed("POST", "/internal/v1/reports/generate", body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-variant"));
    }

    @Test
    void validationErrorsDoNotEchoContent() throws Exception {
        String body = "{\"text\":\"\",\"instruction\":\"MORE_CONCISE\"}";
        mvc.perform(signed("POST", "/internal/v1/refine", body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-failed"));
    }

    @Test
    void refineAndTranscribe() throws Exception {
        mvc.perform(signed("POST", "/internal/v1/refine", "{\"text\":\"Bence bu gerçekten çok kötü.\",\"instruction\":\"MORE_PROFESSIONAL\",\"language\":\"tr\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Bu beklentinin altında."));
        String audio = Base64.getEncoder().encodeToString(new byte[4096]);
        mvc.perform(signed("POST", "/internal/v1/transcribe", "{\"audioBase64\":\"" + audio + "\",\"mimeType\":\"audio/m4a\",\"language\":\"tr\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usage.simulated").value(true));
    }
}
