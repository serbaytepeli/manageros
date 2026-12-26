package com.manageros.core.ai.chatgpt;

import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.ApiException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.ServiceUnavailableException;
import jakarta.annotation.PreDestroy;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Owns each manager's "Sign in with ChatGPT" connection: starting a sign-in on the Mac's loopback callback,
 * validating the callback and ID token, storing the encrypted token set, serialized refresh, revocation and the
 * model catalog. A connection belongs to exactly one ManagerOS account and is only ever used for that account's
 * own AI requests.
 */
@Service
public class ChatGptConnectionService implements ChatGptCallbackServer.Handler {

    public record ConnectStart(String connectUrl, Instant expiresAt, int callbackPort) {
    }

    public record Attempt(String outcome, String code, Instant at) {
    }

    public record PendingView(String connectUrl, Instant expiresAt) {
    }

    public record Status(boolean providerActive, String status, String email, String model, Instant connectedAt,
                         String lastErrorCode, Instant lastErrorAt, PendingView pending, Attempt lastAttempt) {
    }

    public record Models(List<ChatGptOAuthClient.Model> models, String selected) {
    }

    public record Disconnected(boolean revoked, boolean hadTokens) {
    }

    private record Pending(String id, UUID ownerId, String state, String nonce, String verifier, String clientId,
                           boolean newRegistration, String redirectUri, String authorizeUrl, String connectUrl,
                           Instant expiresAt) {
    }

    private static final Logger log = LoggerFactory.getLogger(ChatGptConnectionService.class);

    private final ChatGptConnectionRepository repository;
    private final AuditService audit;
    private final ChatGptOAuthClient oauth;
    private final ChatGptProperties props;
    private final Clock clock;
    private final ChatGptCallbackServer callbackServer;
    private final Map<String, Pending> pendingById = new ConcurrentHashMap<>();
    private final Map<String, Pending> pendingByState = new ConcurrentHashMap<>();
    private final Map<UUID, Attempt> lastAttempt = new ConcurrentHashMap<>();
    private final Map<UUID, ReentrantLock> locks = new ConcurrentHashMap<>();

    public ChatGptConnectionService(ChatGptConnectionRepository repository, ChatGptOAuthClient oauth,
                                    ChatGptProperties props, Clock clock, AuditService audit) {
        this.repository = repository;
        this.audit = audit;
        this.oauth = oauth;
        this.props = props;
        this.clock = clock;
        this.callbackServer = new ChatGptCallbackServer(props, this);
    }

    // ---------------------------------------------------------------- sign-in

    /**
     * Starts a sign-in for {@code ownerId}. The returned URL is opened in a browser on the computer running
     * ManagerOS (the OAuth callback is a 127.0.0.1 loopback, as the flow requires).
     */
    public ConnectStart start(UUID ownerId, boolean newAccount) {
        ChatGptConnection conn = lock(ownerId, () -> {
            ChatGptConnection c = repository.findByOwnerId(ownerId).orElseGet(() -> repository.save(new ChatGptConnection(ownerId)));
            if (newAccount && c.getClientId() != null) {
                c.forgetAccount();
                c = repository.save(c);
            }
            return c;
        });
        synchronized (callbackServer) {
            cancelPending(ownerId);
            return begin(ownerId, conn);
        }
    }

    private ConnectStart begin(UUID ownerId, ChatGptConnection conn) {
        int port = callbackServer.ensureStarted();
        String redirectUri = "http://127.0.0.1:" + port + "/auth/callback";
        boolean registration = conn.getClientId() == null;
        String clientId = registration ? ChatGptProperties.DYNAMIC_CLIENT : conn.getClientId();
        String state = Pkce.random(32);
        String nonce = Pkce.random(32);
        String verifier = Pkce.verifier();
        Map<String, String> q = new LinkedHashMap<>();
        q.put("client_id", clientId);
        if (registration) {
            q.put("agent_name_hint", props.agentName());
        }
        q.put("ext_agent_host_id", conn.getExtAgentHostId());
        if (!registration && conn.getIdToken() != null) {
            q.put("id_token_hint", conn.getIdToken());
        }
        if (!registration && conn.getEmail() != null) {
            q.put("login_hint", conn.getEmail());
        }
        q.put("response_type", "code");
        q.put("redirect_uri", redirectUri);
        q.put("scope", ChatGptProperties.SCOPES);
        q.put("resource", props.resource());
        q.put("state", state);
        q.put("nonce", nonce);
        q.put("code_challenge", Pkce.challenge(verifier));
        q.put("code_challenge_method", "S256");
        if (conn.getStatus() == ChatGptConnection.Status.PLAN_USAGE_DISABLED) {
            q.put("prompt", "consent");
        }
        String authorizeUrl = props.authorizeEndpoint() + "?" + q.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue())).collect(Collectors.joining("&"));
        String id = Pkce.random(24);
        Instant expiresAt = clock.instant().plus(props.pendingTtl());
        Pending p = new Pending(id, ownerId, state, nonce, verifier, registration ? null : clientId, registration,
                redirectUri, authorizeUrl, "http://127.0.0.1:" + port + "/connect/" + id, expiresAt);
        pendingById.put(id, p);
        pendingByState.put(state, p);
        lastAttempt.put(ownerId, new Attempt("PENDING", null, clock.instant()));
        return new ConnectStart(p.connectUrl(), expiresAt, port);
    }

    @Override
    public String authorizeUrl(String pairingId) {
        Pending p = pendingById.get(pairingId);
        return p == null || expired(p) ? null : p.authorizeUrl();
    }

    @Override
    public ChatGptCallbackServer.Page callback(Map<String, String> params) {
        String state = params.get("state");
        Pending p = state == null ? null : pendingByState.remove(state);
        if (p == null || expired(p)) {
            return page(400, "Bu oturum açma isteği tanınmadı veya süresi doldu. Uygulamadan yeniden başlatın. "
                    + "/ This sign-in request is unknown or expired. Start again from the app.");
        }
        pendingById.remove(p.id());
        return finish(p, params);
    }

    @Override
    public void afterCallback() {
        stopListenerIfIdle();
    }

    private ChatGptCallbackServer.Page finish(Pending p, Map<String, String> params) {
        String error = params.get("error");
        if (error != null) {
            boolean denied = "access_denied".equals(error);
            fail(p.ownerId(), denied ? "DENIED" : "FAILED", denied ? "chatgpt-access-denied" : "chatgpt-authorization-failed");
            return page(denied ? 200 : 400, denied
                    ? "ChatGPT bağlantısı iptal edildi. / You cancelled the ChatGPT connection."
                    : "ChatGPT oturum açma başarısız oldu. / ChatGPT sign-in failed.");
        }
        String code = params.get("code");
        if (code == null || code.isBlank()) {
            fail(p.ownerId(), "FAILED", "chatgpt-authorization-failed");
            return page(400, "Yetkilendirme kodu eksik. / The authorization code is missing.");
        }
        String returnedClientId = blankToNull(params.get("client_id"));
        String clientId;
        if (p.newRegistration()) {
            if (returnedClientId == null || ChatGptProperties.DYNAMIC_CLIENT.equals(returnedClientId)) {
                fail(p.ownerId(), "FAILED", "chatgpt-registration-incomplete");
                return page(400, "Kayıt tamamlanmadı. Yeniden deneyin. / Registration did not complete. Try again.");
            }
            clientId = returnedClientId;
        } else {
            if (returnedClientId != null && !returnedClientId.equals(p.clientId())) {
                fail(p.ownerId(), "FAILED", "chatgpt-account-mismatch");
                return page(400, "Farklı bir ChatGPT kaydı döndü; reddedildi. / A different ChatGPT registration was returned and rejected.");
            }
            clientId = p.clientId();
        }
        ChatGptOAuthClient.TokenResponse tokens;
        ChatGptOAuthClient.Identity identity;
        try {
            tokens = oauth.exchangeCode(clientId, code, p.verifier(), p.redirectUri());
            identity = oauth.validateIdToken(tokens.idToken(), clientId, p.nonce());
        } catch (ChatGptOAuthClient.OAuthException e) {
            log.warn("ChatGPT sign-in failed: error={} status={}", e.error(), e.status());
            String failure = "invalid_grant".equals(e.error()) ? "chatgpt-code-expired"
                    : "invalid_id_token".equals(e.error()) || "missing_id_token".equals(e.error()) ? "chatgpt-invalid-identity"
                    : "chatgpt-authorization-failed";
            fail(p.ownerId(), "FAILED", failure);
            return page(400, "ChatGPT oturum açma doğrulanamadı. Yeniden deneyin. / The ChatGPT sign-in could not be verified. Try again.");
        }
        String scope = tokens.scope() != null ? tokens.scope() : params.get("scope");
        boolean planUsage = scope != null && List.of(scope.trim().split("\\s+")).contains(ChatGptProperties.PLAN_SCOPE);
        Instant now = clock.instant();
        String outcome = lock(p.ownerId(), () -> {
            ChatGptConnection conn = repository.findByOwnerId(p.ownerId()).orElse(null);
            if (conn == null) {
                return "chatgpt-not-connected";
            }
            if (!p.newRegistration() && conn.getSubject() != null && !conn.getSubject().equals(identity.subject())) {
                return "chatgpt-account-mismatch";
            }
            conn.connect(clientId, identity.subject(), identity.email(), tokens.idToken(), tokens.accessToken(),
                    tokens.refreshToken(), now.plusSeconds(Math.max(60, tokens.expiresIn())), scope, planUsage, now);
            if (planUsage) {
                selectDefaultModel(conn);
            }
            repository.save(conn);
            audit.record(p.ownerId(), "CHATGPT_CONNECTED", "CHATGPT_CONNECTION", conn.getId());
            return null;
        });
        if (outcome != null) {
            fail(p.ownerId(), "FAILED", outcome);
            return page(400, "Bu ChatGPT hesabı, bağlı olan hesapla eşleşmiyor. Başka bir hesap kullanmak için uygulamada "
                    + "\"Başka hesap\" seçeneğini kullanın. / This ChatGPT account does not match the connected one.");
        }
        if (!planUsage) {
            lastAttempt.put(p.ownerId(), new Attempt("PLAN_USAGE_DISABLED", "chatgpt-plan-usage-disabled", now));
            return page(200, "ChatGPT bağlandı ancak plan kullanımı izni verilmedi. Uygulamadan izni yeniden verin. "
                    + "/ ChatGPT is connected, but ChatGPT plan usage was not authorized.");
        }
        lastAttempt.put(p.ownerId(), new Attempt("CONNECTED", null, now));
        log.info("ChatGPT plan connected for a ManagerOS account");
        return page(200, "ChatGPT planınız ManagerOS'a bağlandı" + (identity.email() == null ? "" : " (" + identity.email() + ")")
                + ". Bu pencereyi kapatıp uygulamaya dönebilirsiniz. / You're using your ChatGPT plan in ManagerOS. "
                + "You can close this window.");
    }

    private void selectDefaultModel(ChatGptConnection conn) {
        try {
            List<ChatGptOAuthClient.Model> models = oauth.models(conn.getAccessToken());
            if (!models.isEmpty() && (conn.getModel() == null
                    || models.stream().noneMatch(m -> m.slug().equals(conn.getModel())))) {
                conn.setModel(models.get(0).slug());
            }
        } catch (ChatGptOAuthClient.OAuthException e) {
            log.info("ChatGPT model list unavailable after sign-in: error={} status={}", e.error(), e.status());
        }
    }

    // ---------------------------------------------------------------- inference credential

    /** Fails fast (before any data is assembled) when this account cannot use its ChatGPT plan. */
    public void checkUsable(UUID ownerId) {
        ChatGptConnection conn = repository.findByOwnerId(ownerId).orElse(null);
        unusable(conn);
    }

    /** The caller's own access token (refreshed when close to expiry) and selected model. */
    public SubscriptionContext.Credential credentialFor(UUID ownerId) {
        return lock(ownerId, () -> {
            ChatGptConnection conn = repository.findByOwnerId(ownerId).orElse(null);
            unusable(conn);
            Instant now = clock.instant();
            if (conn.getAccessExpiresAt() == null || conn.getAccessExpiresAt().isBefore(now.plus(props.refreshSkew()))) {
                conn = refresh(conn);
            }
            if (conn.getModel() == null) {
                selectDefaultModel(conn);
                conn = repository.save(conn);
                if (conn.getModel() == null) {
                    throw new ConflictException("chatgpt-no-model", "No ChatGPT model is available for this account");
                }
            }
            return new SubscriptionContext.Credential(conn.getAccessToken(), conn.getModel());
        });
    }

    private void unusable(ChatGptConnection conn) {
        if (conn == null || conn.getStatus() == ChatGptConnection.Status.NOT_CONNECTED) {
            throw new ConflictException("chatgpt-not-connected", "ChatGPT is not connected for this account. Connect it in Settings.");
        }
        if (conn.getStatus() == ChatGptConnection.Status.REAUTH_REQUIRED || conn.getRefreshToken() == null) {
            throw new ConflictException("chatgpt-reauth-required", "Sign in to ChatGPT again in Settings.");
        }
        if (conn.getStatus() == ChatGptConnection.Status.PLAN_USAGE_DISABLED) {
            throw new ConflictException("chatgpt-plan-usage-disabled", "ChatGPT plan usage is not authorized for ManagerOS.");
        }
    }

    /** Serialized by the per-account lock; the rotated refresh token replaces the old one atomically. */
    private ChatGptConnection refresh(ChatGptConnection conn) {
        Instant now = clock.instant();
        try {
            ChatGptOAuthClient.TokenResponse t = oauth.refresh(conn.getClientId(), conn.getRefreshToken());
            boolean planUsage = t.scope() == null ? conn.scopeSet().contains(ChatGptProperties.PLAN_SCOPE)
                    : List.of(t.scope().trim().split("\\s+")).contains(ChatGptProperties.PLAN_SCOPE);
            conn.refreshed(t.accessToken(), t.refreshToken(), now.plusSeconds(Math.max(60, t.expiresIn())), t.scope(), planUsage);
            ChatGptConnection saved = repository.save(conn);
            if (!planUsage) {
                throw new ConflictException("chatgpt-plan-usage-disabled", "ChatGPT plan usage is not authorized for ManagerOS.");
            }
            return saved;
        } catch (ChatGptOAuthClient.OAuthException e) {
            log.warn("ChatGPT token refresh failed: error={} status={}", e.error(), e.status());
            if ("invalid_client".equals(e.error())) {
                conn.recordError("chatgpt-misconfigured", now);
                repository.save(conn);
                throw new ServiceUnavailableException("chatgpt-misconfigured", "The ChatGPT registration is not valid; connect again");
            }
            if (e.temporary()) {
                throw new ServiceUnavailableException("chatgpt-unavailable", "ChatGPT sign-in is temporarily unavailable");
            }
            if (ChatGptOAuthClient.UNUSABLE_REFRESH.contains(e.error()) || e.status() == 400 || e.status() == 401) {
                conn.requireReauth("chatgpt-reauth-required", now);
                repository.save(conn);
                throw new ConflictException("chatgpt-reauth-required", "Sign in to ChatGPT again in Settings.");
            }
            throw new ServiceUnavailableException("chatgpt-unavailable", "ChatGPT sign-in is temporarily unavailable");
        }
    }

    /** Records plan errors from inference so Settings can explain them; a rejected token forces a refresh. */
    public void onAiError(UUID ownerId, String code) {
        lock(ownerId, () -> {
            repository.findByOwnerId(ownerId).ifPresent(conn -> {
                if ("chatgpt-reauth-required".equals(code)) {
                    conn.expireAccessToken();
                }
                conn.recordError(code, clock.instant());
                repository.save(conn);
            });
            return null;
        });
    }

    public void onAiSuccess(UUID ownerId) {
        repository.findByOwnerId(ownerId).filter(c -> c.getLastErrorCode() != null).ifPresent(conn -> lock(ownerId, () -> {
            repository.findByOwnerId(ownerId).ifPresent(c -> {
                c.clearError();
                repository.save(c);
            });
            return null;
        }));
    }

    // ---------------------------------------------------------------- settings

    public Status status(UUID ownerId, boolean providerActive) {
        ChatGptConnection conn = repository.findByOwnerId(ownerId).orElse(null);
        PendingView pending = pendingById.values().stream().filter(p -> p.ownerId().equals(ownerId) && !expired(p))
                .findFirst().map(p -> new PendingView(p.connectUrl(), p.expiresAt())).orElse(null);
        Attempt attempt = lastAttempt.get(ownerId);
        if (attempt != null && "PENDING".equals(attempt.outcome()) && pending == null) {
            attempt = new Attempt("EXPIRED", "chatgpt-connect-expired", attempt.at());
        }
        if (conn == null) {
            return new Status(providerActive, ChatGptConnection.Status.NOT_CONNECTED.name(), null, null, null, null, null,
                    pending, attempt);
        }
        boolean connected = conn.getStatus() != ChatGptConnection.Status.NOT_CONNECTED;
        return new Status(providerActive, conn.getStatus().name(), connected ? conn.getEmail() : null,
                connected ? conn.getModel() : null, connected ? conn.getConnectedAt() : null, conn.getLastErrorCode(),
                conn.getLastErrorAt(), pending, attempt);
    }

    public Models models(UUID ownerId) {
        SubscriptionContext.Credential credential = credentialFor(ownerId);
        try {
            return new Models(oauth.models(credential.accessToken()), credential.model());
        } catch (ChatGptOAuthClient.OAuthException e) {
            throw modelError(ownerId, e);
        }
    }

    public Models selectModel(UUID ownerId, String slug) {
        Models available = models(ownerId);
        if (available.models().stream().noneMatch(m -> m.slug().equals(slug))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chatgpt-model-unavailable",
                    "This model is not available for your ChatGPT account");
        }
        lock(ownerId, () -> {
            ChatGptConnection conn = repository.findByOwnerId(ownerId).orElseThrow();
            conn.setModel(slug);
            repository.save(conn);
            audit.record(ownerId, "CHATGPT_MODEL_CHANGED", "CHATGPT_CONNECTION", conn.getId());
            return null;
        });
        return new Models(available.models(), slug);
    }

    private ApiException modelError(UUID ownerId, ChatGptOAuthClient.OAuthException e) {
        if (e.status() == 401) {
            onAiError(ownerId, "chatgpt-reauth-required");
            return new ConflictException("chatgpt-reauth-required", "Sign in to ChatGPT again in Settings.");
        }
        if ("subscription_sharing_user_not_eligible".equals(e.error())) {
            onAiError(ownerId, "chatgpt-not-eligible");
            return new ApiException(HttpStatus.FORBIDDEN, "chatgpt-not-eligible",
                    "This ChatGPT account is not eligible to use its plan in ManagerOS");
        }
        if (e.status() == 429) {
            return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "chatgpt-usage-limit", "Your ChatGPT plan usage limit has been reached");
        }
        return new ServiceUnavailableException("chatgpt-unavailable", "ChatGPT is temporarily unavailable");
    }

    /**
     * Signs out: revokes the refresh token (retrying temporary failures), then erases the tokens locally even if
     * revocation could not be confirmed. The host ID and, unless {@code forgetAccount}, the client mapping remain.
     */
    public Disconnected disconnect(UUID ownerId, boolean forgetAccount) {
        cancelPending(ownerId);
        stopListenerIfIdle();
        lastAttempt.remove(ownerId);
        ChatGptConnection conn = repository.findByOwnerId(ownerId).orElse(null);
        if (conn == null) {
            return new Disconnected(true, false);
        }
        String refreshToken = conn.getRefreshToken();
        String clientId = conn.getClientId();
        boolean revoked = refreshToken == null || oauth.revoke(clientId, refreshToken);
        lock(ownerId, () -> {
            ChatGptConnection c = repository.findByOwnerId(ownerId).orElseThrow();
            if (forgetAccount) {
                c.forgetAccount();
            } else {
                c.disconnect();
            }
            repository.save(c);
            audit.record(ownerId, "CHATGPT_DISCONNECTED", "CHATGPT_CONNECTION", c.getId());
            return null;
        });
        log.info("ChatGPT plan disconnected for a ManagerOS account (revocationConfirmed={})", revoked);
        return new Disconnected(revoked, refreshToken != null);
    }

    // ---------------------------------------------------------------- housekeeping

    @Scheduled(fixedDelay = 60_000)
    void sweepExpired() {
        pendingById.values().removeIf(this::expired);
        pendingByState.values().removeIf(this::expired);
        stopListenerIfIdle();
    }

    boolean listenerRunning() {
        return callbackServer.running();
    }

    @PreDestroy
    void shutdown() {
        callbackServer.stop();
    }

    private void cancelPending(UUID ownerId) {
        pendingById.values().removeIf(p -> p.ownerId().equals(ownerId));
        pendingByState.values().removeIf(p -> p.ownerId().equals(ownerId));
    }

    private void stopListenerIfIdle() {
        synchronized (callbackServer) {
            if (pendingById.isEmpty()) {
                callbackServer.stop();
            }
        }
    }

    private boolean expired(Pending p) {
        return clock.instant().isAfter(p.expiresAt());
    }

    private void fail(UUID ownerId, String outcome, String code) {
        lastAttempt.put(ownerId, new Attempt(outcome, code, clock.instant()));
    }

    private <T> T lock(UUID ownerId, java.util.function.Supplier<T> body) {
        ReentrantLock lock = locks.computeIfAbsent(ownerId, k -> new ReentrantLock());
        lock.lock();
        try {
            return body.get();
        } finally {
            lock.unlock();
        }
    }

    private static ChatGptCallbackServer.Page page(int status, String message) {
        return new ChatGptCallbackServer.Page(status, "ManagerOS · ChatGPT", message);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
