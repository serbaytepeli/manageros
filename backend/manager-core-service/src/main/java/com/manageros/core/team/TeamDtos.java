package com.manageros.core.team;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class TeamDtos {

    private TeamDtos() {
    }

    public record TeamMemberRequest(
            @NotBlank @Size(max = 80) String firstName,
            @NotBlank @Size(max = 80) String lastName,
            @Size(max = 80) String displayName,
            @NotNull TeamMember.Role role,
            @NotNull TeamMember.Seniority seniority,
            @Size(max = 120) String customTitle,
            LocalDate joinedOn,
            @Size(max = 4000) String profileNotes,
            LocalDate roleEffectiveFrom,
            Long version) {
    }

    public record TeamMemberResponse(
            UUID id, String firstName, String lastName, String displayName, String fullName,
            TeamMember.Role role, TeamMember.Seniority seniority, String customTitle, LocalDate joinedOn,
            LocalDate leftOn, String profileNotes, TeamMember.Status status, Instant archivedAt,
            Instant createdAt, Instant updatedAt, long version) {

        public static TeamMemberResponse from(TeamMember m) {
            return new TeamMemberResponse(m.getId(), m.getFirstName(), m.getLastName(), m.getDisplayName(),
                    m.fullName(), m.getRole(), m.getSeniority(), m.getCustomTitle(), m.getJoinedOn(), m.getLeftOn(),
                    m.getProfileNotes(), m.getStatus(), m.getArchivedAt(), m.getCreatedAt(), m.getUpdatedAt(),
                    m.getVersion() == null ? 0 : m.getVersion());
        }
    }

    public record RoleHistoryResponse(TeamMember.Role role, TeamMember.Seniority seniority, String customTitle,
                                      LocalDate effectiveFrom, Instant recordedAt) {
    }

    public record ArchiveRequest(LocalDate leftOn) {
    }

    public record PermanentDeleteRequest(@NotBlank String confirmName) {
    }

    public record TeamMemberDetailResponse(TeamMemberResponse member, List<RoleHistoryResponse> roleHistory) {
    }
}
