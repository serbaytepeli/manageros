package com.manageros.core.followup;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "follow_up_history")
public class FollowUpHistory {

    public enum EventType { CREATED, UPDATED, STATUS_CHANGED, RESCHEDULED, SNOOZED, NOTE_ADDED, COMPLETED, REOPENED }

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "follow_up_id", nullable = false)
    private UUID followUpId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false)
    private EventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status")
    private FollowUp.Status fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status")
    private FollowUp.Status toStatus;

    @Column(name = "from_due_date")
    private LocalDate fromDueDate;

    @Column(name = "to_due_date")
    private LocalDate toDueDate;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "note_enc")
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected FollowUpHistory() {
    }

    public FollowUpHistory(FollowUp f, EventType type, FollowUp.Status fromStatus, LocalDate fromDue, String note, Instant now) {
        this.id = UUID.randomUUID();
        this.ownerId = f.getOwnerId();
        this.followUpId = f.getId();
        this.eventType = type;
        this.fromStatus = fromStatus;
        this.toStatus = f.getStatus();
        this.fromDueDate = fromDue;
        this.toDueDate = f.getDueDate();
        this.note = note;
        this.createdAt = now;
    }

    public UUID getId() { return id; }
    public UUID getFollowUpId() { return followUpId; }
    public EventType getEventType() { return eventType; }
    public FollowUp.Status getFromStatus() { return fromStatus; }
    public FollowUp.Status getToStatus() { return toStatus; }
    public LocalDate getFromDueDate() { return fromDueDate; }
    public LocalDate getToDueDate() { return toDueDate; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }
}
