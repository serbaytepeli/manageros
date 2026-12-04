package com.manageros.core.meeting;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class MeetingDtos {

    private MeetingDtos() {
    }

    public record MeetingNoteRequest(
            UUID teamMemberId,
            UUID reportId,
            @NotNull LocalDate meetingDate,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 8000) String notes,
            @Size(max = 4000) String employeeFeedback,
            @Size(max = 4000) String managerCommitments,
            @Size(max = 4000) String agreedActions,
            Long version) {
    }

    public record MeetingNoteResponse(
            UUID id, UUID teamMemberId, String teamMemberName, UUID reportId, LocalDate meetingDate, String title,
            String notes, String employeeFeedback, String managerCommitments, String agreedActions,
            MeetingNote.Source source, Instant createdAt, Instant updatedAt, long version) {

        public static MeetingNoteResponse from(MeetingNote n, String memberName) {
            return new MeetingNoteResponse(n.getId(), n.getTeamMemberId(), memberName, n.getReportId(),
                    n.getMeetingDate(), n.getTitle(), n.getNotes(), n.getEmployeeFeedback(), n.getManagerCommitments(),
                    n.getAgreedActions(), n.getSource(), n.getCreatedAt(), n.getUpdatedAt(),
                    n.getVersion() == null ? 0 : n.getVersion());
        }
    }
}
