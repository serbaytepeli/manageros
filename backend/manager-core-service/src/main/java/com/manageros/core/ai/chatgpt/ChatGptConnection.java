package com.manageros.core.ai.chatgpt;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import com.manageros.core.common.persistence.OwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** One manager's ChatGPT plan connection. Token columns are encrypted; nothing here is ever logged. */
@Entity
@Table(name = "chatgpt_connections")
public class ChatGptConnection extends OwnedEntity {

    /**
     * Only {@code CONNECTED} is usable for AI requests. {@code UNVERIFIED}: signed in with plan usage granted, but
     * the model list could not be read yet. {@code NOT_ELIGIBLE}: OpenAI said this account cannot use its plan here.
     */
    public enum Status { NOT_CONNECTED, CONNECTED, REAUTH_REQUIRED, PLAN_USAGE_DISABLED, NOT_ELIGIBLE, UNVERIFIED }

    @Column(name = "ext_agent_host_id", nullable = false, updatable = false)
    private String extAgentHostId;

    @Column(name = "client_id")
    private String clientId;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "subject_enc")
    private String subject;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "email_enc")
    private String email;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "id_token_enc")
    private String idToken;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "access_token_enc")
    private String accessToken;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "refresh_token_enc")
    private String refreshToken;

    @Column(name = "access_expires_at")
    private Instant accessExpiresAt;

    private String scopes;

    private String model;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "connected_at")
    private Instant connectedAt;

    @Column(name = "last_error_code")
    private String lastErrorCode;

    @Column(name = "last_error_at")
    private Instant lastErrorAt;

    protected ChatGptConnection() {
    }

    /** A new record with an opaque, persistent host ID (RFC 4122 UUID URN; contains no user data). */
    public ChatGptConnection(UUID ownerId) {
        super(ownerId);
        this.extAgentHostId = "urn:uuid:" + UUID.randomUUID();
        this.status = Status.NOT_CONNECTED;
    }

    /** Stores a newly validated token set. {@code status} reflects the granted scopes and the model-list check. */
    public void connect(String clientId, String subject, String email, String idToken, String accessToken,
                        String refreshToken, Instant accessExpiresAt, String scopes, Status status, Instant now) {
        this.clientId = clientId;
        this.subject = subject;
        this.email = email;
        this.idToken = idToken;
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.accessExpiresAt = accessExpiresAt;
        this.scopes = scopes;
        this.status = status;
        this.connectedAt = now;
        this.lastErrorCode = null;
        this.lastErrorAt = null;
    }

    /** Replaces the rotated token set together, as the refresh contract requires. */
    public void refreshed(String accessToken, String refreshToken, Instant accessExpiresAt, String scopes, boolean planUsage) {
        this.accessToken = accessToken;
        if (refreshToken != null && !refreshToken.isBlank()) {
            this.refreshToken = refreshToken;
        }
        this.accessExpiresAt = accessExpiresAt;
        if (scopes != null && !scopes.isBlank()) {
            this.scopes = scopes;
        }
        if (!planUsage) {
            this.status = Status.PLAN_USAGE_DISABLED;
        } else if (this.status == Status.PLAN_USAGE_DISABLED) {
            this.status = Status.UNVERIFIED;
        }
        // A refresh never promotes UNVERIFIED or NOT_ELIGIBLE to CONNECTED: only a model-list check does.
    }

    /** The model list was read with this token set: the connection is usable with {@code model}. */
    public void verified(String model) {
        this.model = model;
        this.status = Status.CONNECTED;
        clearError();
    }

    public void notEligible(Instant now) {
        this.status = Status.NOT_ELIGIBLE;
        recordError("chatgpt-not-eligible", now);
    }

    public void unverified(String code, Instant now) {
        this.status = Status.UNVERIFIED;
        recordError(code, now);
    }

    public boolean hasTokens() {
        return refreshToken != null;
    }

    /** The refresh token is no longer usable: drop tokens, keep the account mapping for re-authorization. */
    public void requireReauth(String code, Instant now) {
        this.accessToken = null;
        this.refreshToken = null;
        this.accessExpiresAt = null;
        this.status = Status.REAUTH_REQUIRED;
        recordError(code, now);
    }

    /** Local sign-out: tokens are erased; client ID, identity and host ID are kept for a later sign-in. */
    public void disconnect() {
        this.accessToken = null;
        this.refreshToken = null;
        this.idToken = null;
        this.accessExpiresAt = null;
        this.status = Status.NOT_CONNECTED;
        this.lastErrorCode = null;
        this.lastErrorAt = null;
    }

    /** Forget the registration so the next sign-in registers a different ChatGPT account. */
    public void forgetAccount() {
        disconnect();
        this.clientId = null;
        this.subject = null;
        this.email = null;
        this.scopes = null;
        this.model = null;
    }

    public void expireAccessToken() {
        this.accessExpiresAt = Instant.EPOCH;
    }

    public void recordError(String code, Instant now) {
        this.lastErrorCode = code;
        this.lastErrorAt = now;
    }

    public void clearError() {
        this.lastErrorCode = null;
        this.lastErrorAt = null;
    }

    public Set<String> scopeSet() {
        return scopes == null ? Set.of() : Arrays.stream(scopes.trim().split("\\s+")).filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    public String getExtAgentHostId() {
        return extAgentHostId;
    }

    public String getClientId() {
        return clientId;
    }

    public String getSubject() {
        return subject;
    }

    public String getEmail() {
        return email;
    }

    public String getIdToken() {
        return idToken;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public Instant getAccessExpiresAt() {
        return accessExpiresAt;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getConnectedAt() {
        return connectedAt;
    }

    public String getLastErrorCode() {
        return lastErrorCode;
    }

    public Instant getLastErrorAt() {
        return lastErrorAt;
    }
}
