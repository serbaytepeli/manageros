package com.manageros.core.capture;

import com.manageros.core.achievement.AchievementDtos.AchievementRequest;
import com.manageros.core.agenda.AgendaDtos.AgendaItemRequest;
import com.manageros.core.followup.FollowUpDtos.FollowUpRequest;
import com.manageros.core.meeting.MeetingDtos.MeetingNoteRequest;
import com.manageros.core.observation.ObservationDtos.ObservationRequest;
import com.manageros.core.strategy.StrategyDtos.StrategicIdeaRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class CaptureDtos {

    private CaptureDtos() {
    }

    /**
     * Record types a capture can propose. COMPLETE_FOLLOW_UP and RESCHEDULE_FOLLOW_UP do not create a record:
     * they change an existing open follow-up of the same manager after confirmation.
     */
    public enum RecordType { OBSERVATION, FOLLOW_UP, AGENDA_ITEM, ACHIEVEMENT, STRATEGIC_IDEA, MEETING_NOTE,
        COMPLETE_FOLLOW_UP, RESCHEDULE_FOLLOW_UP }

    /**
     * @param teamMemberId optional: the note is a task for this team member (opened from the member's page). Records
     *                     that name nobody are assigned to this member, and an unclear task/observation is read as a
     *                     task. The member must be an active member of the caller's team.
     */
    public record AnalyzeRequest(@NotBlank @Size(max = 6000) String text, @Pattern(regexp = "tr|en") String language,
                                 UUID teamMemberId) {
    }

    public record MemberCandidate(UUID id, String name) {
    }

    /** An existing open follow-up a proposal refers to (for completion or rescheduling). */
    public record FollowUpCandidate(UUID id, String title, String teamMemberName, LocalDate dueDate) {
    }

    /** One AI-proposed record. Fields are suggestions; the manager edits and confirms each one explicitly. */
    public record Proposal(
            String proposalId, RecordType type, String title, String description, String sourceText,
            UUID teamMemberId, String teamMemberName, List<MemberCandidate> candidateMembers, String unresolvedMention,
            String sentiment, List<UUID> competencyIds, LocalDate dueDate, String dueDateText, String priority,
            String projectReference, List<String> impactCategories, UUID agendaCategoryId, String timeHorizon,
            double confidence, boolean needsClarification, List<String> clarifications,
            Instant reminderAt, String reminderText, FollowUpCandidate targetFollowUp,
            List<FollowUpCandidate> candidateFollowUps,
            /** The requested reminder day when the time was not said (REMINDER_TIME_REQUIRED); otherwise null. */
            LocalDate reminderDate) {

        Proposal withAssignee(TeamMemberRef member, RecordType newType, double newConfidence, List<String> newClarifications) {
            return new Proposal(proposalId, newType, title, description, sourceText, member.id(), member.name(),
                    candidateMembers, unresolvedMention, newType == RecordType.OBSERVATION && sentiment == null ? "NEUTRAL"
                    : newType == RecordType.OBSERVATION ? sentiment : null, competencyIds, dueDate, dueDateText, priority,
                    projectReference, impactCategories, agendaCategoryId, timeHorizon, newConfidence,
                    CaptureDtos.asksSomething(newClarifications), List.copyOf(newClarifications), reminderAt, reminderText,
                    targetFollowUp, candidateFollowUps, reminderDate);
        }
    }

    /** Codes that only inform: the proposal can be saved as shown (the default reminder time was applied). */
    static final java.util.Set<String> INFORMATIONAL_CLARIFICATIONS = java.util.Set.of("REMINDER_DEFAULT_TIME");

    static boolean asksSomething(java.util.Collection<String> clarifications) {
        return clarifications.stream().anyMatch(c -> !INFORMATIONAL_CLARIFICATIONS.contains(c));
    }

    /** A team member a capture is made for (see {@link AnalyzeRequest#teamMemberId()}). */
    record TeamMemberRef(UUID id, String name) {
    }

    public record DraftResponse(UUID id, String status, String inputText, String language, List<Proposal> proposals,
                                boolean simulated, String provider, String model, Instant createdAt, Instant expiresAt) {
    }

    /**
     * Completion or rescheduling of an existing follow-up. {@code dueDate} is required for rescheduling; a null
     * {@code reminderAt} keeps the follow-up's current reminder.
     */
    public record FollowUpActionRequest(@NotNull UUID followUpId, LocalDate dueDate, Instant reminderAt) {
    }

    public record ConfirmRecord(
            @NotNull RecordType type,
            @Size(max = 20) String proposalId,
            @Valid FollowUpActionRequest followUpAction,
            @Valid ObservationRequest observation,
            @Valid FollowUpRequest followUp,
            @Valid AgendaItemRequest agendaItem,
            @Valid AchievementRequest achievement,
            @Valid StrategicIdeaRequest strategicIdea,
            @Valid MeetingNoteRequest meetingNote) {
    }

    public record ConfirmRequest(@NotNull @Size(min = 1, max = 20) List<@Valid ConfirmRecord> records) {
    }

    public record CreatedRecord(RecordType type, UUID id, String proposalId, String title) {
    }

    public record ConfirmResponse(UUID draftId, List<CreatedRecord> created) {
    }

    public record TranscriptionResponse(String text, boolean simulated, String provider) {
    }
}
