package com.manageros.core.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.manageros.core.ai.AiGateway;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;

/**
 * ChatGPT plan provider through the public API: sign-in on the loopback callback, the caller's own token
 * forwarded (signed) to the AI service, account isolation, error mapping and encryption at rest. OpenAI is a
 * local mock; no real account or token is involved.
 */
class ChatGptSubscriptionIT extends IntegrationTestBase {

    static final MockWebServer OPENAI = new MockWebServer();
    static final RSAKey KEY;
    static final AtomicReference<String> NONCE = new AtomicReference<>();

    static {
        try {
            KEY = new RSAKeyGenerator(2048).keyID("it").generate();
            OPENAI.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest r) {
                    String base = OPENAI.url("/").toString().replaceAll("/$", "");
                    try {
                        return switch (r.getPath() == null ? "" : r.getPath()) {
                            case "/.well-known/openid-configuration" -> json("{\"jwks_uri\":\"" + base + "/jwks\","
                                    + "\"revocation_endpoint\":\"" + base + "/oauth/revoke\"}");
                            case "/jwks" -> json(new JWKSet(KEY.toPublicJWK()).toString());
                            case "/api/accounts/oauth/token" -> json("{\"access_token\":\"it-access-token\","
                                    + "\"refresh_token\":\"it-refresh-token\",\"id_token\":\"" + idToken(base) + "\","
                                    + "\"expires_in\":3600,\"scope\":\"openid profile email offline_access resource.invoke "
                                    + "chatgpt.tokens.use.direct\"}");
                            case "/oauth/revoke" -> new MockResponse().setResponseCode(200);
                            case "/v1/models" -> json("{\"models\":[{\"slug\":\"gpt-it\",\"display_name\":\"GPT IT\","
                                    + "\"visibility\":\"list\"}]}");
                            default -> new MockResponse().setResponseCode(404);
                        };
                    } catch (Exception e) {
                        return new MockResponse().setResponseCode(500);
                    }
                }
            });
            OPENAI.start();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static MockResponse json(String body) {
        return new MockResponse().setHeader("Content-Type", "application/json").setBody(body);
    }

    static String idToken(String issuer) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("it").build(),
                new JWTClaimsSet.Builder().issuer(issuer).subject("it-sub").audience("oaiapp_it")
                        .expirationTime(Date.from(Instant.now().plusSeconds(600))).claim("nonce", NONCE.get())
                        .claim("email", "it-manager@example.test").build());
        jwt.sign(new RSASSASigner(KEY));
        return jwt.serialize();
    }

    @DynamicPropertySource
    static void chatGpt(DynamicPropertyRegistry registry) {
        String base = OPENAI.url("/").toString().replaceAll("/$", "");
        registry.add("manageros.chatgpt.issuer", () -> base);
        registry.add("manageros.chatgpt.api-base-url", () -> base);
        registry.add("manageros.chatgpt.callback-port", () -> "0");
    }

    @Autowired
    AiGateway gateway;

    @Autowired
    JdbcTemplate jdbc;

    final HttpClient browser = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    @BeforeEach
    void chatGptProvider() {
        AI_RESPONSES.put("/internal/v1/info", """
                {"provider":"chatgpt_subscription","model":"chatgpt-plan","simulated":false,"external":true,
                 "processingDestination":"OpenAI – ChatGPT plan","speechProvider":"none","speechAvailable":false,
                 "speechExternal":false,"speechSimulated":false}""");
        ((AtomicReference<?>) ReflectionTestUtils.getField(gateway, "cachedInfo")).set(null);
    }

    void consent(Session s) throws Exception {
        call(post("/api/v1/preferences/external-ai-consent", s, Map.of("granted", true)), 200);
    }

    void connect(Session s) throws Exception {
        JsonNode start = call(post("/api/v1/ai/chatgpt/connect", s, Map.of()), 200);
        HttpResponse<String> redirect = browser.send(HttpRequest.newBuilder(URI.create(start.path("connectUrl").asString())).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(redirect.statusCode()).isEqualTo(302);
        String authorize = redirect.headers().firstValue("Location").orElseThrow();
        Map<String, String> q = new java.util.HashMap<>();
        for (String pair : URI.create(authorize).getRawQuery().split("&")) {
            String[] kv = pair.split("=", 2);
            q.put(java.net.URLDecoder.decode(kv[0], StandardCharsets.UTF_8), java.net.URLDecoder.decode(kv[1], StandardCharsets.UTF_8));
        }
        NONCE.set(q.get("nonce"));
        HttpResponse<String> page = browser.send(HttpRequest.newBuilder(URI.create(q.get("redirect_uri") + "?code=c&state="
                + URLEncoder.encode(q.get("state"), StandardCharsets.UTF_8) + "&client_id=oaiapp_it")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(page.statusCode()).as(page.body()).isEqualTo(200);
    }

    @Test
    void connectedManagerUsesOwnPlanAndOthersCannot() throws Exception {
        Session alice = register();
        Session bob = register();
        consent(alice);
        consent(bob);

        JsonNode before = call(get("/api/v1/ai/chatgpt", alice), 200);
        assertThat(before.path("providerActive").asBoolean()).isTrue();
        assertThat(before.path("status").asString()).isEqualTo("NOT_CONNECTED");

        connect(alice);
        JsonNode status = call(get("/api/v1/ai/chatgpt", alice), 200);
        assertThat(status.path("status").asString()).isEqualTo("CONNECTED");
        assertThat(status.path("email").asString()).isEqualTo("it-manager@example.test");
        assertThat(status.path("model").asString()).isEqualTo("gpt-it");
        assertThat(status.toString()).doesNotContain("it-access-token").doesNotContain("it-refresh-token");

        // Tokens are encrypted at rest.
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select access_token_enc, refresh_token_enc, email_enc from chatgpt_connections where owner_id = ?", alice.userId());
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).values().toString()).doesNotContain("it-access-token").doesNotContain("it-refresh-token")
                .doesNotContain("it-manager@example.test");

        // Alice's AI request carries her own token and model to the AI service.
        AI_RESPONSES.put("/internal/v1/refine", """
                {"text":"Daha yapıcı bir ifade.","usage":{"provider":"chatgpt_subscription","model":"gpt-it","inputTokens":3,
                 "outputTokens":4,"latencyMs":5,"simulated":false,"estimatedCostUsd":null},"promptVersion":"refine@v1"}""");
        JsonNode refined = call(post("/api/v1/ai/refine", alice, Map.of("text", "Bu kötü.", "instruction", "MORE_PROFESSIONAL")), 200);
        assertThat(refined.path("refined").asString()).isEqualTo("Daha yapıcı bir ifade.");
        RecordedRequest toAi = AI_REQUESTS.stream().filter(r -> "/internal/v1/refine".equals(r.getPath())).reduce((a, b) -> b).orElseThrow();
        assertThat(toAi.getHeader("X-ManagerOS-Subscription-Token")).isEqualTo("it-access-token");
        assertThat(toAi.getHeader("X-ManagerOS-Subscription-Model")).isEqualTo("gpt-it");

        // Bob has no connection: refused before anything is sent to the AI service.
        int sent = AI_REQUESTS.size();
        JsonNode refused = call(post("/api/v1/ai/refine", bob, Map.of("text", "Bu kötü.", "instruction", "MORE_PROFESSIONAL")), 409);
        assertThat(refused.path("code").asString()).isEqualTo("chatgpt-not-connected");
        assertThat(AI_REQUESTS.stream().skip(sent).filter(r -> "/internal/v1/refine".equals(r.getPath())).count()).isZero();
        assertThat(call(get("/api/v1/ai/chatgpt", bob), 200).path("email").isNull()).isTrue();

        // Bob cannot disconnect Alice: the endpoint only ever touches the caller's own connection.
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/ai/chatgpt/connection")
                .header("Authorization", "Bearer " + bob.accessToken()), 200);
        assertThat(call(get("/api/v1/ai/chatgpt", alice), 200).path("status").asString()).isEqualTo("CONNECTED");

        // Plan usage limit from the AI service is reported with its own code and shown in Settings.
        AI_RESPONSES.put("/internal/v1/refine", """
                {"type":"about:blank","status":429,"code":"chatgpt-usage-limit","detail":"limit"}""");
        AI_STATUS.put("/internal/v1/refine", 429);
        JsonNode limited = call(post("/api/v1/ai/refine", alice, Map.of("text", "Başka bir metin.", "instruction", "MORE_CONCISE")), 429);
        assertThat(limited.path("code").asString()).isEqualTo("chatgpt-usage-limit");
        assertThat(call(get("/api/v1/ai/chatgpt", alice), 200).path("lastErrorCode").asString()).isEqualTo("chatgpt-usage-limit");

        // Not eligible is a 403 with its own code (never a 401, which would sign the manager out).
        AI_RESPONSES.put("/internal/v1/refine", """
                {"type":"about:blank","status":403,"code":"chatgpt-not-eligible","detail":"no"}""");
        AI_STATUS.put("/internal/v1/refine", 403);
        JsonNode ineligible = call(post("/api/v1/ai/refine", alice, Map.of("text", "Üçüncü metin.", "instruction", "MORE_CONCISE")), 403);
        assertThat(ineligible.path("code").asString()).isEqualTo("chatgpt-not-eligible");
        // From then on the connection is shown as not eligible (not usable) and requests stop before the AI service.
        JsonNode afterIneligible = call(get("/api/v1/ai/chatgpt", alice), 200);
        assertThat(afterIneligible.path("status").asString()).isEqualTo("NOT_ELIGIBLE");
        assertThat(afterIneligible.path("model").isNull()).isTrue();
        long beforeBlocked = AI_REQUESTS.size();
        assertThat(call(post("/api/v1/ai/refine", alice, Map.of("text", "Dördüncü metin.", "instruction", "MORE_CONCISE")), 403)
                .path("code").asString()).isEqualTo("chatgpt-not-eligible");
        assertThat(AI_REQUESTS.size()).isEqualTo(beforeBlocked);
        // "Try again" re-reads the model list; the mock account is eligible again.
        JsonNode rechecked = call(post("/api/v1/ai/chatgpt/recheck", alice, Map.of()), 200);
        assertThat(rechecked.path("status").asString()).isEqualTo("CONNECTED");

        // A stalled ChatGPT stream reaches the app as a timeout with its own code.
        AI_RESPONSES.put("/internal/v1/refine", """
                {"type":"about:blank","status":504,"code":"chatgpt-timeout","detail":"slow"}""");
        AI_STATUS.put("/internal/v1/refine", 504);
        assertThat(call(post("/api/v1/ai/refine", alice, Map.of("text", "Beşinci metin.", "instruction", "MORE_CONCISE")), 504)
                .path("code").asString()).isEqualTo("chatgpt-timeout");
        assertThat(call(get("/api/v1/ai/chatgpt", alice), 200).path("status").asString()).isEqualTo("CONNECTED");

        // Models and disconnect.
        JsonNode models = call(get("/api/v1/ai/chatgpt/models", alice), 200);
        assertThat(models.path("models").get(0).path("slug").asString()).isEqualTo("gpt-it");
        JsonNode disconnected = call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/v1/ai/chatgpt/connection").header("Authorization", "Bearer " + alice.accessToken()), 200);
        assertThat(disconnected.path("revoked").asBoolean()).isTrue();
        assertThat(call(get("/api/v1/ai/chatgpt", alice), 200).path("status").asString()).isEqualTo("NOT_CONNECTED");
        Map<String, Object> row = jdbc.queryForMap(
                "select access_token_enc, refresh_token_enc, client_id from chatgpt_connections where owner_id = ?", alice.userId());
        assertThat(row.get("access_token_enc")).isNull();
        assertThat(row.get("refresh_token_enc")).isNull();
        assertThat(row.get("client_id")).isEqualTo("oaiapp_it");
    }

    @Test
    void connectIsRefusedWhenTheProviderIsNotEnabled() throws Exception {
        AI_RESPONSES.put("/internal/v1/info", """
                {"provider":"deterministic","model":"rules","simulated":true,"external":false,"processingDestination":"local",
                 "speechProvider":"none","speechAvailable":false,"speechExternal":false,"speechSimulated":false}""");
        ((AtomicReference<?>) ReflectionTestUtils.getField(gateway, "cachedInfo")).set(null);
        Session s = register();
        JsonNode r = call(post("/api/v1/ai/chatgpt/connect", s, Map.of()), 409);
        assertThat(r.path("code").asString()).isEqualTo("chatgpt-provider-disabled");
        assertThat(call(get("/api/v1/ai/chatgpt", s), 200).path("providerActive").asBoolean()).isFalse();
    }

    @Test
    void consentIsStillRequired() throws Exception {
        Session s = register();
        JsonNode r = call(post("/api/v1/ai/refine", s, Map.of("text", "Bu kötü.", "instruction", "MORE_PROFESSIONAL")), 409);
        assertThat(r.path("code").asString()).isEqualTo("external-ai-consent-required");
    }
}
