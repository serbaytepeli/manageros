package com.manageros.core.followup;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class FollowUpDtos {

    private FollowUpDtos() {
    }

    public enum View { ALL, TODAY, OVERDUE, UPCOMING, CRITICAL, WAITING, OPEN, COMPLETED }

    public record FollowUpRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            UUID teamMemberId,
            @Size(max = 200) String projectReference,
            UUID observationId,
            UUID strategicIdeaId,
            @NotNull FollowUp.Priority priority,
            LocalDate dueDate,
            Instant reminderAt,
            FollowUp.Recurrence recurrence,
            boolean remindUntilCompleted,
            Long version) {
    }

    public record CompleteRequest(@Size(max = 4000) String completionNotes, Long version) {
    }

    public record RescheduleRequest(@NotNull LocalDate dueDate, Instant reminderAt, @Size(max = 1000) String reason,
                                    Long version) {
    }

    public record SnoozeRequest(@NotNull Instant until, Long version) {
    }

    public record StatusUpdateRequest(@NotNull FollowUp.Status status, @Size(max = 2000) String note,
                                      LocalDate nextFollowUpDate, Instant reminderAt, Long version) {
    }

    public record NoteRequest(@NotBlank @Size(max = 2000) String note) {
    }

    public record FollowUpResponse(
            UUID id, String title, String description, UUID teamMemberId, String teamMemberName,
            String projectReference, UUID observationId, UUID strategicIdeaId, FollowUp.Priority priority,
            FollowUp.Status status, LocalDate originalDueDate, LocalDate dueDate, Instant reminderAt,
            FollowUp.Recurrence recurrence, boolean remindUntilCompleted, boolean overdue, boolean deadlineChanged,
            String completionNotes, Instant completedAt, Instant createdAt, Instant updatedAt, long version) {
    }

    public record HistoryResponse(UUID id, FollowUpHistory.EventType eventType, FollowUp.Status fromStatus,
                                  FollowUp.Status toStatus, LocalDate fromDueDate, LocalDate toDueDate, String note,
                                  Instant createdAt) {

        public static HistoryResponse from(FollowUpHistory h) {
            return new HistoryResponse(h.getId(), h.getEventType(), h.getFromStatus(), h.getToStatus(),
                    h.getFromDueDate(), h.getToDueDate(), h.getNote(), h.getCreatedAt());
        }
    }

    public record FollowUpDetailResponse(FollowUpResponse followUp, List<HistoryResponse> history) {
    }

    public record FollowUpCounts(int today, int overdue, int upcoming, int critical, int waiting, int open) {
    }
}
