package com.manageros.core.capture;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** Server-side Smart Capture analysis awaiting the manager's review. Nothing is persisted as a record yet. */
@Entity
@Table(name = "smart_capture_drafts")
public class CaptureDraft {

    public enum Status { PENDING_REVIEW, CONFIRMED, DISCARDED }

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "input_text_enc", nullable = false)
    private String inputText;

    @Column(nullable = false)
    private String language;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING_REVIEW;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "proposals_enc")
    private String proposals;

    @Column(name = "ai_provider")
    private String aiProvider;

    @Column(name = "ai_model")
    private String aiModel;

    @Column(name = "prompt_version")
    private String promptVersion;

    @Column(nullable = false)
    private boolean simulated;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Version
    private Long version;

    protected CaptureDraft() {
    }

    public CaptureDraft(UUID ownerId, String inputText, String language, Instant now, Instant expiresAt) {
        this.id = UUID.randomUUID();
        this.ownerId = ownerId;
        this.inputText = inputText;
        this.language = language;
        this.createdAt = now;
        this.expiresAt = expiresAt;
    }

    public UUID getId() { return id; }
    public UUID getOwnerId() { return ownerId; }
    public String getInputText() { return inputText; }
    public String getLanguage() { return language; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public String getProposals() { return proposals; }
    public void setProposals(String proposals) { this.proposals = proposals; }
    public String getAiProvider() { return aiProvider; }
    public void setAiProvider(String v) { this.aiProvider = v; }
    public String getAiModel() { return aiModel; }
    public void setAiModel(String v) { this.aiModel = v; }
    public String getPromptVersion() { return promptVersion; }
    public void setPromptVersion(String v) { this.promptVersion = v; }
    public boolean isSimulated() { return simulated; }
    public void setSimulated(boolean v) { this.simulated = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(Instant v) { this.confirmedAt = v; }
}
