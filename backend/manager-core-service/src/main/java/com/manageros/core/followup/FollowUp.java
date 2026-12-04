package com.manageros.core.followup;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import com.manageros.core.common.persistence.OwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "follow_ups")
public class FollowUp extends OwnedEntity {

    public enum Priority { NORMAL, HIGH, CRITICAL }

    public enum Status {
        OPEN, IN_PROGRESS, WAITING_FOR_RESPONSE, COMPLETED, CANCELLED;

        public boolean isClosed() {
            return this == COMPLETED || this == CANCELLED;
        }
    }

    public enum Recurrence { NONE, DAILY, WEEKDAYS, WEEKLY }

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "title_enc", nullable = false)
    private String title;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "description_enc")
    private String description;

    @Column(name = "team_member_id")
    private UUID teamMemberId;

    @Column(name = "project_reference")
    private String projectReference;

    @Column(name = "observation_id")
    private UUID observationId;

    @Column(name = "strategic_idea_id")
    private UUID strategicIdeaId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Priority priority = Priority.NORMAL;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.OPEN;

    @Column(name = "original_due_date")
    private LocalDate originalDueDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "reminder_at")
    private Instant reminderAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Recurrence recurrence = Recurrence.NONE;

    @Column(name = "remind_until_completed", nullable = false)
    private boolean remindUntilCompleted;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "completion_notes_enc")
    private String completionNotes;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected FollowUp() {
    }

    public FollowUp(UUID ownerId) {
        super(ownerId);
    }

    /** Overdue is derived, never stored: an open item whose current deadline has passed. */
    public boolean isOverdue(LocalDate today) {
        return !status.isClosed() && dueDate != null && dueDate.isBefore(today);
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public UUID getTeamMemberId() { return teamMemberId; }
    public void setTeamMemberId(UUID teamMemberId) { this.teamMemberId = teamMemberId; }
    public String getProjectReference() { return projectReference; }
    public void setProjectReference(String projectReference) { this.projectReference = projectReference; }
    public UUID getObservationId() { return observationId; }
    public void setObservationId(UUID observationId) { this.observationId = observationId; }
    public UUID getStrategicIdeaId() { return strategicIdeaId; }
    public void setStrategicIdeaId(UUID strategicIdeaId) { this.strategicIdeaId = strategicIdeaId; }
    public Priority getPriority() { return priority; }
    public void setPriority(Priority priority) { this.priority = priority; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public LocalDate getOriginalDueDate() { return originalDueDate; }
    public void setOriginalDueDate(LocalDate originalDueDate) { this.originalDueDate = originalDueDate; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public Instant getReminderAt() { return reminderAt; }
    public void setReminderAt(Instant reminderAt) { this.reminderAt = reminderAt; }
    public Recurrence getRecurrence() { return recurrence; }
    public void setRecurrence(Recurrence recurrence) { this.recurrence = recurrence; }
    public boolean isRemindUntilCompleted() { return remindUntilCompleted; }
    public void setRemindUntilCompleted(boolean remindUntilCompleted) { this.remindUntilCompleted = remindUntilCompleted; }
    public String getCompletionNotes() { return completionNotes; }
    public void setCompletionNotes(String completionNotes) { this.completionNotes = completionNotes; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
