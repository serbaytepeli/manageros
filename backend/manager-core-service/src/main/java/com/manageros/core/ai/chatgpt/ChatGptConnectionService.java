package com.manageros.core.ai.chatgpt;

import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.ApiException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.ServiceUnavailableException;
import jakarta.annotation.PreDestroy;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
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
 *
 * <p>Concurrency. Every change to an account's connection happens under that account's lock, which also
 * serializes refreshes of the rotating refresh token. Each sign-in attempt carries an <em>epoch</em>; starting a
 * new attempt or disconnecting moves the epoch on, so a callback that completes later for a cancelled attempt
 * can never store its tokens (they are revoked instead). Network calls to OpenAI during a callback run outside
 * the lock; the epoch is re-checked under the lock before anything is saved.
 */
@Service
public class ChatGptConnectionService implements ChatGptCallbackServer.Handler {

    public record ConnectStart(String connectUrl, Instant expiresAt, int callbackPort) {
    }

    /**
     * Outcome of the latest sign-in attempt: PENDING (waiting for the browser), COMPLETING (callback received,
     * tokens being validated), CONNECTED, UNVERIFIED, NOT_ELIGIBLE, PLAN_USAGE_DISABLED, SWITCH_FAILED (an account
     * switch whose new account was not usable; {@code code} says why and the current connection was kept), DENIED,
     * FAILED, EXPIRED.
     */
    public record Attempt(String outcome, String code, Instant at) {
    }

    public record PendingView(String connectUrl, Instant expiresAt) {
    }

    public record Status(boolean providerActive, String status, String email, String model, Instant connectedAt,
                         String lastErrorCode, Instant lastErrorAt, PendingView pending, Attempt lastAttempt,
                         boolean inProgress) {
    }

    public record Models(List<ChatGptOAuthClient.Model> models, String selected) {
    }

    public record Disconnected(boolean revoked, boolean hadTokens) {
    }

    private record Pending(String id, UUID ownerId, long epoch, String state, String nonce, String verifier,
                           String clientId, boolean newRegistration, String redirectUri, String authorizeUrl,
                           String connectUrl, Instant expiresAt) {
    }

    /** Result of reading the model list with a token set. */
    private record Verification(ChatGptConnection.Status status, List<ChatGptOAuthClient.Model> models, String code) {
    }

    /** What a callback decided under the lock; revocations happen after the lock is released. */
    private record Stored(String failure, String newRefreshToRevoke, String newClientId, String oldRefreshToRevoke,
                          String oldClientId) {
    }

    static final String COMPLETING = "COMPLETING";
    /** An account switch whose new account was not usable; the current connection was kept. */
    static final String SWITCH_FAILED = "SWITCH_FAILED";
    private static final Duration COMPLETING_TIMEOUT = Duration.ofMinutes(2);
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
    private final Map<UUID, Long> epochs = new ConcurrentHashMap<>();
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
     * ManagerOS (the OAuth callback is a 127.0.0.1 loopback, as the flow requires). Any earlier attempt of this
     * account is cancelled.
     *
     * <p>{@code newAccount} registers a different ChatGPT account. The current connection stays as it is, and in
     * use, until the new account's sign-in has been validated; only then is it replaced and its session revoked.
     */
    public ConnectStart start(UUID ownerId, boolean newAccount) {
        return lock(ownerId, () -> {
            ChatGptConnection conn = repository.findByOwnerId(ownerId)
                    .orElseGet(() -> repository.save(new ChatGptConnection(ownerId)));
            long epoch = nextEpoch(ownerId);
            synchronized (callbackServer) {
                cancelPending(ownerId);
                return begin(ownerId, conn, newAccount || conn.getClientId() == null, epoch);
            }
        });
    }

    private ConnectStart begin(UUID ownerId, ChatGptConnection conn, boolean registration, long epoch) {
        int port = callbackServer.ensureStarted();
        String redirectUri = "http://127.0.0.1:" + port + "/auth/callback";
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
        if (!registration && conn.getStatus() == ChatGptConnection.Status.PLAN_USAGE_DISABLED) {
            q.put("prompt", "consent");
        }
        String authorizeUrl = props.authorizeEndpoint() + "?" + q.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue())).collect(Collectors.joining("&"));
        String id = Pkce.random(24);
        Instant expiresAt = clock.instant().plus(props.pendingTtl());
        Pending p = new Pending(id, ownerId, epoch, state, nonce, verifier, registration ? null : clientId, registration,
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
        Pending p = state == null ? null : pendingByState.get(state);
        // remove(key, value) makes each state single-use even if the browser delivers the callback twice at once.
        if (p == null || expired(p) || !pendingByState.remove(state, p)) {
            return page(400, "Bu oturum açma isteği tanınmadı, iptal edildi veya süresi doldu. Uygulamadan yeniden "
                    + "başlatın. / This sign-in request is unknown, cancelled or expired. Start again from the app.");
        }
        // Mark the attempt as completing before the pending entry disappears, so status never reports "expired"
        // while the tokens are being exchanged and validated.
        recordIfCurrent(p, new Attempt(COMPLETING, null, clock.instant()));
        pendingById.remove(p.id());
        try {
            return finish(p, params);
        } catch (RuntimeException e) {
            log.warn("ChatGPT sign-in failed unexpectedly: {}", e.getClass().getSimpleName());
            recordIfCurrent(p, new Attempt("FAILED", "chatgpt-authorization-failed", clock.instant()));
            return page(500, "ChatGPT oturum açma tamamlanamadı. Yeniden deneyin. / The ChatGPT sign-in could not be "
                    + "completed. Try again.");
        }
    }

    @Override
    public void afterCallback() {
        stopListenerIfIdle();
    }

    private ChatGptCallbackServer.Page finish(Pending p, Map<String, String> params) {
        String error = params.get("error");
        if (error != null) {
            boolean denied = "access_denied".equals(error);
            fail(p, denied ? "DENIED" : "FAILED", denied ? "chatgpt-access-denied" : "chatgpt-authorization-failed");
            return page(denied ? 200 : 400, denied
                    ? "ChatGPT bağlantısı iptal edildi. / You cancelled the ChatGPT connection."
                    : "ChatGPT oturum açma başarısız oldu. / ChatGPT sign-in failed.");
        }
        String code = params.get("code");
        if (code == null || code.isBlank()) {
            fail(p, "FAILED", "chatgpt-authorization-failed");
            return page(400, "Yetkilendirme kodu eksik. / The authorization code is missing.");
        }
        String returnedClientId = blankToNull(params.get("client_id"));
        String clientId;
        if (p.newRegistration()) {
            if (returnedClientId == null || ChatGptProperties.DYNAMIC_CLIENT.equals(returnedClientId)) {
                fail(p, "FAILED", "chatgpt-registration-incomplete");
                return page(400, "Kayıt tamamlanmadı. Yeniden deneyin. / Registration did not complete. Try again.");
            }
            clientId = returnedClientId;
        } else {
            if (returnedClientId != null && !returnedClientId.equals(p.clientId())) {
                fail(p, "FAILED", "chatgpt-account-mismatch");
                return page(400, "Farklı bir ChatGPT kaydı döndü; reddedildi. / A different ChatGPT registration was returned and rejected.");
            }
            clientId = p.clientId();
        }
        if (!isCurrent(p)) {
            // Cancelled (disconnect or a newer attempt) before the code was exchanged: do not create a session.
            return cancelledPage();
        }
        ChatGptOAuthClient.TokenResponse tokens;
        ChatGptOAuthClient.Identity identity;
        try {
            tokens = oauth.exchangeCode(clientId, code, p.verifier(), p.redirectUri());
        } catch (ChatGptOAuthClient.OAuthException e) {
            log.warn("ChatGPT sign-in failed: error={} status={}", e.error(), e.status());
            fail(p, "FAILED", "invalid_grant".equals(e.error()) ? "chatgpt-code-expired" : "chatgpt-authorization-failed");
            return page(400, "ChatGPT oturum açma doğrulanamadı. Yeniden deneyin. / The ChatGPT sign-in could not be verified. Try again.");
        }
        try {
            identity = oauth.validateIdToken(tokens.idToken(), clientId, p.nonce());
        } catch (ChatGptOAuthClient.OAuthException e) {
            log.warn("ChatGPT sign-in failed: error={} status={}", e.error(), e.status());
            revokeQuietly(clientId, tokens.refreshToken());
            fail(p, "FAILED", "chatgpt-invalid-identity");
            return page(400, "ChatGPT kimliği doğrulanamadı. Yeniden deneyin. / The ChatGPT identity could not be verified. Try again.");
        }
        // Plan usage is authorized only by the scopes granted in the token endpoint response. The callback's
        // "scope" parameter is not proof of anything and is ignored; a response without "scope" grants nothing.
        boolean planUsage = scopes(tokens.scope()).contains(ChatGptProperties.PLAN_SCOPE);
        Verification verification = planUsage ? verify(tokens.accessToken())
                : new Verification(ChatGptConnection.Status.PLAN_USAGE_DISABLED, List.of(), "chatgpt-plan-usage-disabled");
        Instant now = clock.instant();
        Stored stored = lock(p.ownerId(), () -> {
            if (!isCurrent(p)) {
                return new Stored("CANCELLED", tokens.refreshToken(), clientId, null, null);
            }
            ChatGptConnection conn = repository.findByOwnerId(p.ownerId()).orElse(null);
            if (conn == null) {
                return new Stored("chatgpt-not-connected", tokens.refreshToken(), clientId, null, null);
            }
            if (!p.newRegistration() && conn.getSubject() != null && !conn.getSubject().equals(identity.subject())) {
                return new Stored("chatgpt-account-mismatch", tokens.refreshToken(), clientId, null, null);
            }
            String oldRefresh = conn.getRefreshToken();
            String oldClient = conn.getClientId();
            boolean switching = p.newRegistration() && oldClient != null;
            if (switching && conn.hasTokens() && verification.status() != ChatGptConnection.Status.CONNECTED) {
                // The new account signed in but is not usable (plan usage not granted, not eligible, models not
                // readable). The current connection is kept exactly as it is; the new session is revoked below.
                lastAttempt.put(p.ownerId(), new Attempt(SWITCH_FAILED, verification.code(), now));
                return new Stored(SWITCH_FAILED, tokens.refreshToken(), clientId, null, null);
            }
            if (switching) {
                // Only now, with the new account fully validated (or nothing usable to keep), is the previous
                // registration replaced.
                conn.forgetAccount();
            }
            conn.connect(clientId, identity.subject(), identity.email(), tokens.idToken(), tokens.accessToken(),
                    tokens.refreshToken(), now.plusSeconds(Math.max(60, tokens.expiresIn())), tokens.scope(),
                    verification.status(), now);
            if (verification.status() == ChatGptConnection.Status.CONNECTED) {
                conn.verified(chooseModel(conn.getModel(), verification.models()));
            } else if (verification.code() != null) {
                conn.recordError(verification.code(), now);
            }
            repository.save(conn);
            audit.record(p.ownerId(), "CHATGPT_CONNECTED", "CHATGPT_CONNECTION", conn.getId());
            lastAttempt.put(p.ownerId(), new Attempt(verification.status().name(), verification.code(), now));
            boolean replaced = oldRefresh != null && !oldRefresh.equals(tokens.refreshToken());
            return new Stored(null, null, null, replaced ? oldRefresh : null, replaced ? oldClient : null);
        });
        if (stored.newRefreshToRevoke() != null || "CANCELLED".equals(stored.failure())) {
            revokeQuietly(stored.newClientId(), stored.newRefreshToRevoke());
        }
        if (stored.oldRefreshToRevoke() != null) {
            // The previous session (other account, or an earlier sign-in of the same one) is no longer used.
            revokeQuietly(stored.oldClientId(), stored.oldRefreshToRevoke());
        }
        if ("CANCELLED".equals(stored.failure())) {
            return cancelledPage();
        }
        if (SWITCH_FAILED.equals(stored.failure())) {
            log.info("ChatGPT account switch rejected: new account not usable ({}); current connection kept",
                    verification.status());
            return page(200, "Hesap değiştirilemedi: " + switchReasonTr(verification.status())
                    + " Mevcut ChatGPT bağlantınız değişmedi ve kullanılmaya devam ediyor. / The account was not switched: "
                    + switchReasonEn(verification.status()) + " Your current ChatGPT connection is unchanged.");
        }
        if (stored.failure() != null) {
            fail(p, "FAILED", stored.failure());
            if (!"chatgpt-account-mismatch".equals(stored.failure())) {
                return page(400, "ChatGPT bağlantısı kaydedilemedi. Uygulamadan yeniden başlatın. / The ChatGPT "
                        + "connection could not be saved. Start again from the app.");
            }
            return page(400, "Bu ChatGPT hesabı, bağlı olan hesapla eşleşmiyor. Başka bir hesap kullanmak için uygulamada "
                    + "\"Başka hesap\" seçeneğini kullanın. / This ChatGPT account does not match the connected one.");
        }
        return switch (verification.status()) {
            case CONNECTED -> {
                log.info("ChatGPT plan connected for a ManagerOS account");
                yield page(200, "ChatGPT planınız ManagerOS'a bağlandı" + (identity.email() == null ? "" : " (" + identity.email() + ")")
                        + ". Bu pencereyi kapatıp uygulamaya dönebilirsiniz. / You're using your ChatGPT plan in ManagerOS. "
                        + "You can close this window.");
            }
            case PLAN_USAGE_DISABLED -> page(200, "ChatGPT'ye giriş yapıldı ancak plan kullanımı izni verilmedi. Uygulamadan "
                    + "izni yeniden verin. / Signed in, but ChatGPT plan usage was not authorized.");
            case NOT_ELIGIBLE -> page(200, "Bu ChatGPT hesabı planını ManagerOS'ta kullanamıyor. Ayrıntılar uygulamada. "
                    + "/ This ChatGPT account cannot use its plan in ManagerOS.");
            default -> page(200, "ChatGPT'ye giriş yapıldı ancak hesabınızın modelleri şu anda alınamadı. Uygulamada "
                    + "\"Tekrar dene\"ye dokunun. / Signed in, but your models could not be loaded yet. Tap \"Try again\" in the app.");
        };
    }

    private static String switchReasonTr(ChatGptConnection.Status status) {
        return switch (status) {
            case PLAN_USAGE_DISABLED -> "yeni hesap için plan kullanımı izni verilmedi.";
            case NOT_ELIGIBLE -> "yeni hesap planını ManagerOS'ta kullanamıyor.";
            default -> "yeni hesabın modelleri alınamadı.";
        };
    }

    private static String switchReasonEn(ChatGptConnection.Status status) {
        return switch (status) {
            case PLAN_USAGE_DISABLED -> "plan usage was not authorized for the new account.";
            case NOT_ELIGIBLE -> "the new account cannot use its plan in ManagerOS.";
            default -> "the new account's models could not be loaded.";
        };
    }

    // ---------------------------------------------------------------- verification

    /**
     * Reads the account's model list with {@code accessToken}. The connection is usable only when this succeeds
     * with at least one model; otherwise the reason is kept so Settings can explain it.
     */
    private Verification verify(String accessToken) {
        try {
            List<ChatGptOAuthClient.Model> models = oauth.models(accessToken);
            if (models.isEmpty()) {
                return new Verification(ChatGptConnection.Status.UNVERIFIED, List.of(), "chatgpt-no-model");
            }
            return new Verification(ChatGptConnection.Status.CONNECTED, models, null);
        } catch (ChatGptOAuthClient.OAuthException e) {
            log.info("ChatGPT model list unavailable: error={} status={}", e.error(), e.status());
            if ("subscription_sharing_user_not_eligible".equals(e.error())) {
                return new Verification(ChatGptConnection.Status.NOT_ELIGIBLE, List.of(), "chatgpt-not-eligible");
            }
            if (e.status() == 401) {
                return new Verification(ChatGptConnection.Status.UNVERIFIED, List.of(), "chatgpt-reauth-required");
            }
            if (e.status() == 429) {
                return new Verification(ChatGptConnection.Status.UNVERIFIED, List.of(), "chatgpt-usage-limit");
            }
            return new Verification(ChatGptConnection.Status.UNVERIFIED, List.of(), "chatgpt-models-unavailable");
        }
    }

    private static String chooseModel(String current, List<ChatGptOAuthClient.Model> models) {
        return current != null && models.stream().anyMatch(m -> m.slug().equals(current)) ? current : models.get(0).slug();
    }

    /**
     * Applies a verification to the saved connection (under the account lock) and throws the matching error when
     * the connection is still not usable.
     */
    private ChatGptConnection applyVerification(ChatGptConnection conn, Verification v) {
        Instant now = clock.instant();
        switch (v.status()) {
            case CONNECTED -> conn.verified(chooseModel(conn.getModel(), v.models()));
            case NOT_ELIGIBLE -> conn.notEligible(now);
            default -> {
                if ("chatgpt-reauth-required".equals(v.code())) {
                    conn.expireAccessToken();
                }
                conn.unverified(v.code(), now);
            }
        }
        ChatGptConnection saved = repository.save(conn);
        if (v.status() != ChatGptConnection.Status.CONNECTED) {
            throw verificationError(v.code());
        }
        return saved;
    }

    private static ApiException verificationError(String code) {
        return switch (code) {
            case "chatgpt-not-eligible" -> new ApiException(HttpStatus.FORBIDDEN, code,
                    "This ChatGPT account is not eligible to use its plan in ManagerOS");
            case "chatgpt-reauth-required" -> new ConflictException(code, "Sign in to ChatGPT again in Settings.");
            case "chatgpt-usage-limit" -> new ApiException(HttpStatus.TOO_MANY_REQUESTS, code,
                    "Your ChatGPT plan usage limit has been reached");
            case "chatgpt-no-model" -> new ConflictException(code, "No ChatGPT model is available for this account");
            default -> new ServiceUnavailableException("chatgpt-models-unavailable",
                    "Your ChatGPT models could not be loaded; try again");
        };
    }

    /** Re-checks the model list from Settings ("Try again"), e.g. after an eligibility or network problem. */
    public Status recheck(UUID ownerId, boolean providerActive) {
        lock(ownerId, () -> {
            ChatGptConnection conn = repository.findByOwnerId(ownerId).orElse(null);
            if (conn == null || !conn.hasTokens() || conn.getStatus() == ChatGptConnection.Status.NOT_CONNECTED) {
                throw new ConflictException("chatgpt-not-connected", "ChatGPT is not connected for this account. Connect it in Settings.");
            }
            if (conn.getStatus() == ChatGptConnection.Status.REAUTH_REQUIRED) {
                throw new ConflictException("chatgpt-reauth-required", "Sign in to ChatGPT again in Settings.");
            }
            if (conn.getStatus() == ChatGptConnection.Status.PLAN_USAGE_DISABLED) {
                throw new ConflictException("chatgpt-plan-usage-disabled", "ChatGPT plan usage is not authorized for ManagerOS.");
            }
            conn = refreshIfNeeded(conn);
            applyVerification(conn, verify(conn.getAccessToken()));
            return null;
        });
        return status(ownerId, providerActive);
    }

    // ---------------------------------------------------------------- inference credential

    /** Fails fast (before any data is assembled) when this account cannot use its ChatGPT plan. */
    public void checkUsable(UUID ownerId) {
        unusable(repository.findByOwnerId(ownerId).orElse(null));
    }

    /**
     * The caller's own access token (refreshed when close to expiry) and selected model. An UNVERIFIED connection
     * is checked again here; only a CONNECTED one yields a credential.
     */
    public SubscriptionContext.Credential credentialFor(UUID ownerId) {
        return lock(ownerId, () -> {
            ChatGptConnection conn = repository.findByOwnerId(ownerId).orElse(null);
            unusable(conn);
            conn = refreshIfNeeded(conn);
            if (conn.getStatus() != ChatGptConnection.Status.CONNECTED || conn.getModel() == null) {
                conn = applyVerification(conn, verify(conn.getAccessToken()));
            }
            return new SubscriptionContext.Credential(conn.getAccessToken(), conn.getModel());
        });
    }

    private void unusable(ChatGptConnection conn) {
        if (conn == null || conn.getStatus() == ChatGptConnection.Status.NOT_CONNECTED) {
            throw new ConflictException("chatgpt-not-connected", "ChatGPT is not connected for this account. Connect it in Settings.");
        }
        if (conn.getStatus() == ChatGptConnection.Status.REAUTH_REQUIRED || !conn.hasTokens()) {
            throw new ConflictException("chatgpt-reauth-required", "Sign in to ChatGPT again in Settings.");
        }
        if (conn.getStatus() == ChatGptConnection.Status.PLAN_USAGE_DISABLED) {
            throw new ConflictException("chatgpt-plan-usage-disabled", "ChatGPT plan usage is not authorized for ManagerOS.");
        }
        if (conn.getStatus() == ChatGptConnection.Status.NOT_ELIGIBLE) {
            throw verificationError("chatgpt-not-eligible");
        }
    }

    private ChatGptConnection refreshIfNeeded(ChatGptConnection conn) {
        Instant now = clock.instant();
        if (conn.getAccessExpiresAt() == null || conn.getAccessExpiresAt().isBefore(now.plus(props.refreshSkew()))) {
            return refresh(conn);
        }
        return conn;
    }

    /**
     * Must run under the account lock, which serializes refreshes: the rotated refresh token replaces the old one
     * together with the access token, and a disconnect waiting for the lock always sees the latest refresh token.
     */
    private ChatGptConnection refresh(ChatGptConnection conn) {
        Instant now = clock.instant();
        try {
            ChatGptOAuthClient.TokenResponse t = oauth.refresh(conn.getClientId(), conn.getRefreshToken());
            // A refresh without "scope" keeps the grant (the request omits scope); the stored scopes are the ones
            // granted by the token endpoint at sign-in.
            boolean planUsage = (t.scope() == null ? conn.scopeSet() : scopes(t.scope())).contains(ChatGptProperties.PLAN_SCOPE);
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
                // Keep the credentials: a temporary failure is not a disconnection.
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

    /**
     * Records a plan error from inference so Settings can explain it. Applied only if the connection still holds
     * the token the failed request used: a late error from before a disconnect, a refresh or an account switch
     * must not touch the current connection.
     */
    public void onAiError(UUID ownerId, String code, String usedAccessToken) {
        lock(ownerId, () -> {
            repository.findByOwnerId(ownerId)
                    .filter(conn -> conn.hasTokens() && Objects.equals(conn.getAccessToken(), usedAccessToken))
                    .ifPresent(conn -> {
                        Instant now = clock.instant();
                        if ("chatgpt-reauth-required".equals(code)) {
                            conn.expireAccessToken();
                        }
                        if ("chatgpt-not-eligible".equals(code)) {
                            conn.notEligible(now);
                        } else {
                            conn.recordError(code, now);
                        }
                        repository.save(conn);
                    });
            return null;
        });
    }

    public void onAiSuccess(UUID ownerId, String usedAccessToken) {
        boolean hasError = repository.findByOwnerId(ownerId).map(c -> c.getLastErrorCode() != null).orElse(false);
        if (!hasError) {
            return;
        }
        lock(ownerId, () -> {
            repository.findByOwnerId(ownerId)
                    .filter(c -> c.getStatus() == ChatGptConnection.Status.CONNECTED
                            && Objects.equals(c.getAccessToken(), usedAccessToken))
                    .ifPresent(c -> {
                        c.clearError();
                        repository.save(c);
                    });
            return null;
        });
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
        if (attempt != null && COMPLETING.equals(attempt.outcome())
                && attempt.at().plus(COMPLETING_TIMEOUT).isBefore(clock.instant())) {
            attempt = new Attempt("FAILED", "chatgpt-authorization-failed", attempt.at());
        }
        boolean inProgress = pending != null || attempt != null && COMPLETING.equals(attempt.outcome());
        if (conn == null) {
            return new Status(providerActive, ChatGptConnection.Status.NOT_CONNECTED.name(), null, null, null, null, null,
                    pending, attempt, inProgress);
        }
        boolean signedIn = conn.getStatus() != ChatGptConnection.Status.NOT_CONNECTED;
        return new Status(providerActive, conn.getStatus().name(), signedIn ? conn.getEmail() : null,
                conn.getStatus() == ChatGptConnection.Status.CONNECTED ? conn.getModel() : null,
                signedIn ? conn.getConnectedAt() : null, conn.getLastErrorCode(), conn.getLastErrorAt(), pending, attempt,
                inProgress);
    }

    public Models models(UUID ownerId) {
        SubscriptionContext.Credential credential = credentialFor(ownerId);
        try {
            return new Models(oauth.models(credential.accessToken()), credential.model());
        } catch (ChatGptOAuthClient.OAuthException e) {
            throw modelError(ownerId, credential.accessToken(), e);
        }
    }

    public Models selectModel(UUID ownerId, String slug) {
        Models available = models(ownerId);
        if (available.models().stream().noneMatch(m -> m.slug().equals(slug))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chatgpt-model-unavailable",
                    "This model is not available for your ChatGPT account");
        }
        lock(ownerId, () -> {
            ChatGptConnection conn = repository.findByOwnerId(ownerId)
                    .filter(c -> c.getStatus() == ChatGptConnection.Status.CONNECTED)
                    .orElseThrow(() -> new ConflictException("chatgpt-not-connected",
                            "ChatGPT is not connected for this account. Connect it in Settings."));
            conn.setModel(slug);
            repository.save(conn);
            audit.record(ownerId, "CHATGPT_MODEL_CHANGED", "CHATGPT_CONNECTION", conn.getId());
            return null;
        });
        return new Models(available.models(), slug);
    }

    private ApiException modelError(UUID ownerId, String usedToken, ChatGptOAuthClient.OAuthException e) {
        if (e.status() == 401) {
            onAiError(ownerId, "chatgpt-reauth-required", usedToken);
            return new ConflictException("chatgpt-reauth-required", "Sign in to ChatGPT again in Settings.");
        }
        if ("subscription_sharing_user_not_eligible".equals(e.error())) {
            onAiError(ownerId, "chatgpt-not-eligible", usedToken);
            return verificationError("chatgpt-not-eligible");
        }
        if (e.status() == 429) {
            return verificationError("chatgpt-usage-limit");
        }
        return verificationError("chatgpt-models-unavailable");
    }

    /**
     * Signs out. Under the account lock (so no refresh can rotate the token in between, and any refresh in progress
     * has finished) the latest refresh token is taken and the tokens are erased; pending sign-ins are cancelled so a
     * late callback cannot reconnect. The taken refresh token is then revoked, retrying temporary failures. The
     * host ID and, unless {@code forgetAccount}, the client mapping remain.
     */
    public Disconnected disconnect(UUID ownerId, boolean forgetAccount) {
        String[] taken = lock(ownerId, () -> {
            nextEpoch(ownerId);
            cancelPending(ownerId);
            lastAttempt.remove(ownerId);
            ChatGptConnection conn = repository.findByOwnerId(ownerId).orElse(null);
            if (conn == null) {
                return null;
            }
            String[] t = {conn.getClientId(), conn.getRefreshToken()};
            if (forgetAccount) {
                conn.forgetAccount();
            } else {
                conn.disconnect();
            }
            repository.save(conn);
            audit.record(ownerId, "CHATGPT_DISCONNECTED", "CHATGPT_CONNECTION", conn.getId());
            return t;
        });
        stopListenerIfIdle();
        if (taken == null) {
            return new Disconnected(true, false);
        }
        String refreshToken = taken[1];
        boolean revoked = refreshToken == null || oauth.revoke(taken[0], refreshToken);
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

    private long nextEpoch(UUID ownerId) {
        return epochs.merge(ownerId, 1L, Long::sum);
    }

    private boolean isCurrent(Pending p) {
        return epochs.getOrDefault(p.ownerId(), 0L) == p.epoch();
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

    /** Records an attempt's outcome unless that attempt was cancelled or superseded meanwhile. */
    private void recordIfCurrent(Pending p, Attempt attempt) {
        lock(p.ownerId(), () -> {
            if (isCurrent(p)) {
                lastAttempt.put(p.ownerId(), attempt);
            }
            return null;
        });
    }

    private void fail(Pending p, String outcome, String code) {
        recordIfCurrent(p, new Attempt(outcome, code, clock.instant()));
    }

    private void revokeQuietly(String clientId, String refreshToken) {
        if (clientId != null && refreshToken != null && !oauth.revoke(clientId, refreshToken)) {
            log.warn("ChatGPT session revocation was not confirmed for an unused token set");
        }
    }

    private static List<String> scopes(String scope) {
        return scope == null || scope.isBlank() ? List.of() : Arrays.asList(scope.trim().split("\\s+"));
    }

    private <T> T lock(UUID ownerId, Supplier<T> body) {
        ReentrantLock lock = locks.computeIfAbsent(ownerId, k -> new ReentrantLock());
        lock.lock();
        try {
            return body.get();
        } finally {
            lock.unlock();
        }
    }

    private static ChatGptCallbackServer.Page cancelledPage() {
        return page(409, "Bu oturum açma isteği uygulamadan iptal edildi; bağlantı kurulmadı. / This sign-in was "
                + "cancelled in the app; ChatGPT was not connected.");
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
