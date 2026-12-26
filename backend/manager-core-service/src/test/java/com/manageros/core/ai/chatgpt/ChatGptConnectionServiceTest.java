package com.manageros.core.ai.chatgpt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.ApiException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/**
 * "Sign in with ChatGPT" connection lifecycle against a mock OpenAI auth server and API. No real account,
 * token or network access is used.
 */
class ChatGptConnectionServiceTest {

    static final String ISSUED = "oaiapp_test_client";
    static final String SUB = "user-sub-1";
    static final String PLAN_SCOPES = ChatGptProperties.SCOPES;

    MockWebServer openai;
    RSAKey key;
    MutableClock clock;
    ChatGptConnectionService service;
    final Map<UUID, ChatGptConnection> db = new ConcurrentHashMap<>();
    final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    final ObjectMapper mapper = new ObjectMapper();
    final HttpClient browser = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    final UUID alice = UUID.randomUUID();
    final UUID bob = UUID.randomUUID();

    // Per-test behaviour of the mock auth server.
    volatile String idTokenNonce;
    volatile String idTokenAudience = ISSUED;
    volatile String idTokenSubject = SUB;
    volatile String grantedScope = PLAN_SCOPES;
    volatile Function<RecordedRequest, MockResponse> tokenOverride;
    volatile Function<RecordedRequest, MockResponse> revokeOverride;
    final AtomicInteger refreshCounter = new AtomicInteger();

    @BeforeEach
    void setUp() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("k1").generate();
        openai = new MockWebServer();
        openai.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest r) {
                requests.add(r);
                String path = r.getPath() == null ? "" : r.getPath();
                try {
                    if (path.equals("/.well-known/openid-configuration")) {
                        return json("{\"issuer\":\"" + issuer() + "\",\"jwks_uri\":\"" + issuer() + "/jwks\","
                                + "\"revocation_endpoint\":\"" + issuer() + "/oauth/revoke\"}");
                    }
                    if (path.equals("/jwks")) {
                        return json(new JWKSet(key.toPublicJWK()).toString());
                    }
                    if (path.equals("/api/accounts/oauth/token")) {
                        if (tokenOverride != null) {
                            return tokenOverride.apply(r);
                        }
                        Map<String, String> form = form(r);
                        if ("refresh_token".equals(form.get("grant_type"))) {
                            int n = refreshCounter.incrementAndGet();
                            return json("{\"access_token\":\"access-" + (n + 1) + "\",\"refresh_token\":\"refresh-" + (n + 1)
                                    + "\",\"token_type\":\"Bearer\",\"expires_in\":3600,\"scope\":\"" + grantedScope + "\"}");
                        }
                        return json("{\"access_token\":\"access-1\",\"refresh_token\":\"refresh-1\",\"id_token\":\""
                                + idToken() + "\",\"token_type\":\"Bearer\",\"expires_in\":3600,\"scope\":\"" + grantedScope + "\"}");
                    }
                    if (path.equals("/oauth/revoke")) {
                        return revokeOverride != null ? revokeOverride.apply(r) : new MockResponse().setResponseCode(200);
                    }
                    if (path.equals("/v1/models")) {
                        return json("{\"models\":[{\"slug\":\"gpt-plan-b\",\"display_name\":\"Plan B\",\"visibility\":\"list\"},"
                                + "{\"slug\":\"hidden\",\"display_name\":\"Hidden\",\"visibility\":\"hide\"},"
                                + "{\"slug\":\"gpt-plan-a\",\"display_name\":\"Plan A\",\"visibility\":\"list\"}]}");
                    }
                } catch (Exception e) {
                    return new MockResponse().setResponseCode(500);
                }
                return new MockResponse().setResponseCode(404);
            }
        });
        openai.start();
        clock = new MutableClock(Instant.parse("2026-12-26T10:00:00Z"));
        ChatGptProperties props = new ChatGptProperties(issuer(), issuer(), null, 0, "127.0.0.1", "ManagerOS",
                Duration.ofMinutes(10), Duration.ofMinutes(2), Duration.ofSeconds(5));
        ChatGptConnectionRepository repo = mock(ChatGptConnectionRepository.class);
        when(repo.findByOwnerId(any())).thenAnswer(i -> Optional.ofNullable(db.get(i.<UUID>getArgument(0))));
        when(repo.save(any())).thenAnswer(i -> {
            ChatGptConnection c = i.getArgument(0);
            db.put(c.getOwnerId(), c);
            return c;
        });
        service = new ChatGptConnectionService(repo, new ChatGptOAuthClient(props, mapper), props, clock,
                mock(AuditService.class));
    }

    @AfterEach
    void tearDown() throws Exception {
        service.shutdown();
        openai.shutdown();
    }

    String issuer() {
        return openai.url("/").toString().replaceAll("/$", "");
    }

    static MockResponse json(String body) {
        return new MockResponse().setHeader("Content-Type", "application/json").setBody(body);
    }

    static Map<String, String> form(RecordedRequest r) {
        Map<String, String> m = new HashMap<>();
        for (String pair : r.getBody().clone().readUtf8().split("&")) {
            int i = pair.indexOf('=');
            m.put(URLDecoder.decode(pair.substring(0, i), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    static Map<String, String> query(String url) {
        return ChatGptCallbackServer.query(URI.create(url));
    }

    String idToken() throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer()).subject(idTokenSubject).audience(idTokenAudience)
                .expirationTime(Date.from(Instant.now().plusSeconds(600))).issueTime(new Date())
                .claim("nonce", idTokenNonce).claim("email", "manager@example.test").build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    /** Opens the pairing link like the Mac's browser does and returns the OpenAI authorize URL. */
    String openConnectLink(ChatGptConnectionService.ConnectStart start) throws Exception {
        HttpResponse<String> r = browser.send(HttpRequest.newBuilder(URI.create(start.connectUrl())).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(302);
        assertThat(r.headers().firstValue("Referrer-Policy")).contains("no-referrer");
        return r.headers().firstValue("Location").orElseThrow();
    }

    HttpResponse<String> callback(int port, String query) throws Exception {
        return browser.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/auth/callback?" + query)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    static String enc(String s) {
        return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    /** Full new-registration sign-in for {@code owner}. */
    ChatGptConnectionService.ConnectStart connect(UUID owner) throws Exception {
        ChatGptConnectionService.ConnectStart start = service.start(owner, false);
        Map<String, String> q = query(openConnectLink(start));
        idTokenNonce = q.get("nonce");
        HttpResponse<String> r = callback(start.callbackPort(), "code=auth-code&state=" + enc(q.get("state"))
                + "&client_id=" + ISSUED + "&scope=" + enc(PLAN_SCOPES));
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        return start;
    }

    long tokenRequests() {
        return requests.stream().filter(r -> "/api/accounts/oauth/token".equals(r.getPath())).count();
    }

    // ------------------------------------------------------------------ sign-in

    @Test
    void authorizeRequestFollowsTheDocumentedNewRegistrationShape() throws Exception {
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        assertThat(start.connectUrl()).startsWith("http://127.0.0.1:" + start.callbackPort() + "/connect/");
        String url = openConnectLink(start);
        assertThat(url).startsWith(issuer() + "/api/accounts/authorize?");
        Map<String, String> q = query(url);
        assertThat(q.get("client_id")).isEqualTo("dynamic_agent_client");
        assertThat(q.get("agent_name_hint")).isEqualTo("ManagerOS");
        assertThat(q.get("ext_agent_host_id")).startsWith("urn:uuid:").doesNotContain("@");
        assertThat(q.get("response_type")).isEqualTo("code");
        assertThat(q.get("redirect_uri")).isEqualTo("http://127.0.0.1:" + start.callbackPort() + "/auth/callback");
        assertThat(q.get("scope")).isEqualTo("openid profile email offline_access resource.invoke chatgpt.tokens.use.direct");
        assertThat(q.get("resource")).isEqualTo("https://api.openai.com/v1");
        assertThat(q.get("code_challenge_method")).isEqualTo("S256");
        assertThat(q.get("code_challenge")).doesNotContain("=");
        assertThat(q.get("state")).hasSizeGreaterThan(30);
        assertThat(q.get("nonce")).hasSizeGreaterThan(30).isNotEqualTo(q.get("state"));
        assertThat(url).doesNotContain("+");
    }

    @Test
    void successfulSignInExchangesWithIssuedClientIdAndStoresTheConnection() throws Exception {
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        Map<String, String> q = query(openConnectLink(start));
        idTokenNonce = q.get("nonce");
        HttpResponse<String> page = callback(start.callbackPort(), "code=auth-code&state=" + enc(q.get("state"))
                + "&client_id=" + ISSUED);
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).doesNotContain("access-1").doesNotContain("refresh-1");

        RecordedRequest exchange = requests.stream().filter(r -> "/api/accounts/oauth/token".equals(r.getPath())).findFirst().orElseThrow();
        Map<String, String> form = form(exchange);
        assertThat(form.get("grant_type")).isEqualTo("authorization_code");
        assertThat(form.get("client_id")).isEqualTo(ISSUED);
        assertThat(form.get("code")).isEqualTo("auth-code");
        assertThat(form.get("redirect_uri")).isEqualTo(q.get("redirect_uri"));
        assertThat(form.get("resource")).isEqualTo("https://api.openai.com/v1");
        assertThat(Pkce.challenge(form.get("code_verifier"))).isEqualTo(q.get("code_challenge"));
        assertThat(form).doesNotContainKey("client_secret");

        ChatGptConnection c = db.get(alice);
        assertThat(c.getStatus()).isEqualTo(ChatGptConnection.Status.CONNECTED);
        assertThat(c.getClientId()).isEqualTo(ISSUED);
        assertThat(c.getSubject()).isEqualTo(SUB);
        assertThat(c.getEmail()).isEqualTo("manager@example.test");
        assertThat(c.getModel()).isEqualTo("gpt-plan-b");
        assertThat(service.status(alice, true).status()).isEqualTo("CONNECTED");
        assertThat(service.status(alice, true).lastAttempt().outcome()).isEqualTo("CONNECTED");
        for (int i = 0; i < 50 && service.listenerRunning(); i++) {
            Thread.sleep(50);
        }
        assertThat(service.listenerRunning()).isFalse();

        // The state is single-use: replaying the callback does nothing.
        long before = tokenRequests();
        assertThat(service.callback(Map.of("code", "auth-code", "state", q.get("state"))).status()).isEqualTo(400);
        assertThat(tokenRequests()).isEqualTo(before);
    }

    @Test
    void accessDeniedStopsWithoutExchange() throws Exception {
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        Map<String, String> q = query(openConnectLink(start));
        assertThat(callback(start.callbackPort(), "error=access_denied&state=" + enc(q.get("state"))).statusCode()).isEqualTo(200);
        assertThat(tokenRequests()).isZero();
        assertThat(service.status(alice, true).lastAttempt().code()).isEqualTo("chatgpt-access-denied");
        assertThat(db.get(alice).getStatus()).isEqualTo(ChatGptConnection.Status.NOT_CONNECTED);
    }

    @Test
    void unknownStateIsRejectedWithoutExchange() throws Exception {
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        openConnectLink(start);
        assertThat(callback(start.callbackPort(), "code=x&state=forged&client_id=" + ISSUED).statusCode()).isEqualTo(400);
        assertThat(tokenRequests()).isZero();
    }

    @Test
    void newRegistrationWithoutIssuedClientIdIsIncomplete() throws Exception {
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        Map<String, String> q = query(openConnectLink(start));
        assertThat(callback(start.callbackPort(), "code=x&state=" + enc(q.get("state"))).statusCode()).isEqualTo(400);
        assertThat(tokenRequests()).isZero();
        assertThat(service.status(alice, true).lastAttempt().code()).isEqualTo("chatgpt-registration-incomplete");
    }

    @Test
    void nonceMismatchIsRejected() throws Exception {
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        Map<String, String> q = query(openConnectLink(start));
        idTokenNonce = "another-nonce";
        assertThat(callback(start.callbackPort(), "code=x&state=" + enc(q.get("state")) + "&client_id=" + ISSUED).statusCode())
                .isEqualTo(400);
        assertThat(db.get(alice).getStatus()).isEqualTo(ChatGptConnection.Status.NOT_CONNECTED);
        assertThat(db.get(alice).getAccessToken()).isNull();
        assertThat(service.status(alice, true).lastAttempt().code()).isEqualTo("chatgpt-invalid-identity");
    }

    @Test
    void wrongAudienceIsRejected() throws Exception {
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        Map<String, String> q = query(openConnectLink(start));
        idTokenNonce = q.get("nonce");
        idTokenAudience = "oaiapp_someone_else";
        assertThat(callback(start.callbackPort(), "code=x&state=" + enc(q.get("state")) + "&client_id=" + ISSUED).statusCode())
                .isEqualTo(400);
        assertThat(db.get(alice).getAccessToken()).isNull();
    }

    @Test
    void forgedSignatureIsRejected() throws Exception {
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        Map<String, String> q = query(openConnectLink(start));
        idTokenNonce = q.get("nonce");
        RSAKey attacker = new RSAKeyGenerator(2048).keyID("k1").generate();
        RSAKey real = key;
        key = attacker;
        String forged = idToken();
        key = real;
        tokenOverride = r -> json("{\"access_token\":\"a\",\"refresh_token\":\"r\",\"id_token\":\"" + forged
                + "\",\"expires_in\":3600,\"scope\":\"" + PLAN_SCOPES + "\"}");
        assertThat(callback(start.callbackPort(), "code=x&state=" + enc(q.get("state")) + "&client_id=" + ISSUED).statusCode())
                .isEqualTo(400);
        assertThat(db.get(alice).getAccessToken()).isNull();
    }

    @Test
    void missingPlanScopeMarksPlanUsageDisabledAndBlocksInference() throws Exception {
        grantedScope = "openid profile email offline_access resource.invoke";
        connect(alice);
        assertThat(db.get(alice).getStatus()).isEqualTo(ChatGptConnection.Status.PLAN_USAGE_DISABLED);
        assertThatThrownBy(() -> service.credentialFor(alice))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("chatgpt-plan-usage-disabled"));
        // Re-enabling asks for consent again with the saved client ID and full scopes.
        Map<String, String> q = query(openConnectLink(service.start(alice, false)));
        assertThat(q.get("prompt")).isEqualTo("consent");
        assertThat(q.get("client_id")).isEqualTo(ISSUED);
        assertThat(q).doesNotContainKey("agent_name_hint");
    }

    @Test
    void reauthorizationReusesClientIdAndRejectsADifferentOne() throws Exception {
        connect(alice);
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        Map<String, String> q = query(openConnectLink(start));
        assertThat(q.get("client_id")).isEqualTo(ISSUED);
        assertThat(q.get("id_token_hint")).isNotBlank();
        assertThat(q.get("login_hint")).isEqualTo("manager@example.test");
        long before = tokenRequests();
        assertThat(callback(start.callbackPort(), "code=x&state=" + enc(q.get("state")) + "&client_id=oaiapp_other").statusCode())
                .isEqualTo(400);
        assertThat(tokenRequests()).isEqualTo(before);
        assertThat(service.status(alice, true).lastAttempt().code()).isEqualTo("chatgpt-account-mismatch");
    }

    @Test
    void reauthorizationWithADifferentChatGptAccountIsRejected() throws Exception {
        connect(alice);
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        Map<String, String> q = query(openConnectLink(start));
        idTokenNonce = q.get("nonce");
        idTokenSubject = "someone-else";
        assertThat(callback(start.callbackPort(), "code=x&state=" + enc(q.get("state"))).statusCode()).isEqualTo(400);
        assertThat(db.get(alice).getSubject()).isEqualTo(SUB);
    }

    @Test
    void connectLinkExpires() throws Exception {
        ChatGptConnectionService.ConnectStart start = service.start(alice, false);
        clock.advance(Duration.ofMinutes(11));
        HttpResponse<String> r = browser.send(HttpRequest.newBuilder(URI.create(start.connectUrl())).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(404);
        assertThat(service.status(alice, true).lastAttempt().outcome()).isEqualTo("EXPIRED");
    }

    // ------------------------------------------------------------------ isolation

    @Test
    void anotherManagerCannotUseThisConnection() throws Exception {
        connect(alice);
        assertThat(service.credentialFor(alice).accessToken()).isEqualTo("access-1");
        assertThatThrownBy(() -> service.credentialFor(bob))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("chatgpt-not-connected"));
        assertThat(service.status(bob, true).status()).isEqualTo("NOT_CONNECTED");
        assertThat(service.status(bob, true).email()).isNull();
        // Bob's own sign-in gets its own host ID and registration.
        ChatGptConnectionService.ConnectStart bobStart = service.start(bob, false);
        Map<String, String> q = query(openConnectLink(bobStart));
        assertThat(q.get("client_id")).isEqualTo("dynamic_agent_client");
        assertThat(q.get("ext_agent_host_id")).isNotEqualTo(db.get(alice).getExtAgentHostId());
        // Alice's pairing link cannot complete Bob's attempt and vice versa: state is per attempt.
        assertThat(service.authorizeUrl("not-a-pairing")).isNull();
    }

    // ------------------------------------------------------------------ refresh

    @Test
    void expiredAccessTokenIsRefreshedAndRotated() throws Exception {
        connect(alice);
        clock.advance(Duration.ofMinutes(59));
        SubscriptionContext.Credential c = service.credentialFor(alice);
        assertThat(c.accessToken()).isEqualTo("access-2");
        assertThat(c.model()).isEqualTo("gpt-plan-b");
        assertThat(db.get(alice).getRefreshToken()).isEqualTo("refresh-2");
        RecordedRequest refresh = requests.stream().filter(r -> "/api/accounts/oauth/token".equals(r.getPath()))
                .filter(r -> form(r).get("grant_type").equals("refresh_token")).findFirst().orElseThrow();
        Map<String, String> form = form(refresh);
        assertThat(form.get("client_id")).isEqualTo(ISSUED);
        assertThat(form.get("refresh_token")).isEqualTo("refresh-1");
        assertThat(form.get("resource")).isEqualTo("https://api.openai.com/v1");
        assertThat(form).doesNotContainKey("scope");
    }

    @Test
    void concurrentCallsRefreshOnlyOnce() throws Exception {
        connect(alice);
        clock.advance(Duration.ofMinutes(59));
        ExecutorService pool = Executors.newFixedThreadPool(6);
        List<Future<SubscriptionContext.Credential>> results = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            results.add(pool.submit(() -> service.credentialFor(alice)));
        }
        for (Future<SubscriptionContext.Credential> f : results) {
            assertThat(f.get().accessToken()).isEqualTo("access-2");
        }
        pool.shutdown();
        assertThat(refreshCounter.get()).isEqualTo(1);
    }

    @Test
    void unusableRefreshTokenRequiresReauthorization() throws Exception {
        connect(alice);
        clock.advance(Duration.ofHours(2));
        tokenOverride = r -> new MockResponse().setResponseCode(400).setHeader("Content-Type", "application/json")
                .setBody("{\"error\":\"refresh_token_reused\"}");
        assertThatThrownBy(() -> service.credentialFor(alice))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("chatgpt-reauth-required"));
        ChatGptConnection c = db.get(alice);
        assertThat(c.getStatus()).isEqualTo(ChatGptConnection.Status.REAUTH_REQUIRED);
        assertThat(c.getAccessToken()).isNull();
        assertThat(c.getRefreshToken()).isNull();
        assertThat(c.getClientId()).isEqualTo(ISSUED);
    }

    @Test
    void temporaryRefreshFailureKeepsCredentials() throws Exception {
        connect(alice);
        clock.advance(Duration.ofHours(2));
        tokenOverride = r -> new MockResponse().setResponseCode(503);
        assertThatThrownBy(() -> service.credentialFor(alice))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("chatgpt-unavailable"));
        assertThat(db.get(alice).getRefreshToken()).isEqualTo("refresh-1");
        assertThat(db.get(alice).getStatus()).isEqualTo(ChatGptConnection.Status.CONNECTED);
    }

    @Test
    void rejectedAccessTokenDuringInferenceForcesRefresh() throws Exception {
        connect(alice);
        service.onAiError(alice, "chatgpt-reauth-required");
        assertThat(service.credentialFor(alice).accessToken()).isEqualTo("access-2");
        service.onAiError(alice, "chatgpt-usage-limit");
        assertThat(service.status(alice, true).lastErrorCode()).isEqualTo("chatgpt-usage-limit");
        service.onAiSuccess(alice);
        assertThat(service.status(alice, true).lastErrorCode()).isNull();
    }

    // ------------------------------------------------------------------ models

    @Test
    void modelsKeepServerOrderAndOnlyListedOnes() throws Exception {
        connect(alice);
        ChatGptConnectionService.Models models = service.models(alice);
        assertThat(models.models()).extracting(ChatGptOAuthClient.Model::slug).containsExactly("gpt-plan-b", "gpt-plan-a");
        assertThat(models.models().get(0).displayName()).isEqualTo("Plan B");
        RecordedRequest r = requests.stream().filter(x -> "/v1/models".equals(x.getPath())).reduce((a, b) -> b).orElseThrow();
        assertThat(r.getHeader("Authorization")).isEqualTo("Bearer access-1");

        assertThat(service.selectModel(alice, "gpt-plan-a").selected()).isEqualTo("gpt-plan-a");
        assertThat(service.credentialFor(alice).model()).isEqualTo("gpt-plan-a");
        assertThatThrownBy(() -> service.selectModel(alice, "hidden"))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("chatgpt-model-unavailable"));
    }

    // ------------------------------------------------------------------ disconnect

    @Test
    void disconnectRevokesAndErasesTokensButKeepsRegistration() throws Exception {
        connect(alice);
        String hostId = db.get(alice).getExtAgentHostId();
        ChatGptConnectionService.Disconnected d = service.disconnect(alice, false);
        assertThat(d.revoked()).isTrue();
        RecordedRequest revoke = requests.stream().filter(r -> "/oauth/revoke".equals(r.getPath())).findFirst().orElseThrow();
        Map<String, String> form = form(revoke);
        assertThat(form.get("token")).isEqualTo("refresh-1");
        assertThat(form.get("token_type_hint")).isEqualTo("refresh_token");
        assertThat(form.get("client_id")).isEqualTo(ISSUED);
        ChatGptConnection c = db.get(alice);
        assertThat(c.getStatus()).isEqualTo(ChatGptConnection.Status.NOT_CONNECTED);
        assertThat(c.getAccessToken()).isNull();
        assertThat(c.getRefreshToken()).isNull();
        assertThat(c.getIdToken()).isNull();
        assertThat(c.getClientId()).isEqualTo(ISSUED);
        assertThat(c.getExtAgentHostId()).isEqualTo(hostId);
        assertThatThrownBy(() -> service.credentialFor(alice))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("chatgpt-not-connected"));
    }

    @Test
    void unconfirmedRevocationStillErasesLocally() throws Exception {
        connect(alice);
        revokeOverride = r -> new MockResponse().setResponseCode(502);
        ChatGptConnectionService.Disconnected d = service.disconnect(alice, false);
        assertThat(d.revoked()).isFalse();
        assertThat(requests.stream().filter(r -> "/oauth/revoke".equals(r.getPath())).count()).isEqualTo(3);
        assertThat(db.get(alice).getRefreshToken()).isNull();
    }

    @Test
    void disconnectDuringPendingSignInStopsTheListener() throws Exception {
        service.start(alice, false);
        assertThat(service.listenerRunning()).isTrue();
        service.disconnect(alice, false);
        assertThat(service.listenerRunning()).isFalse();
    }

    @Test
    void forgettingTheAccountStartsANewRegistration() throws Exception {
        connect(alice);
        service.disconnect(alice, true);
        Map<String, String> q = query(openConnectLink(service.start(alice, false)));
        assertThat(q.get("client_id")).isEqualTo("dynamic_agent_client");
        assertThat(q).doesNotContainKey("login_hint");
    }

    static final class MutableClock extends Clock {
        private volatile Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
