package com.manageros.core.agenda;

import com.manageros.core.followup.FollowUp;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class AgendaDtos {

    private AgendaDtos() {
    }

    public record CategoryRequest(@NotBlank @Size(max = 80) String name, Integer sortOrder, Boolean enabled, Long version) {
    }

    public record CategoryUpdateRequest(@Size(max = 80) String name, Integer sortOrder, Boolean enabled, Long version) {
    }

    public record ReorderRequest(@NotNull @Size(min = 1, max = 30) List<UUID> orderedIds) {
    }

    public record CategoryResponse(UUID id, String code, String name, int sortOrder, boolean enabled, boolean builtIn,
                                   long version) {

        public static CategoryResponse from(AgendaCategory c) {
            return new CategoryResponse(c.getId(), c.getCode(), c.getName(), c.getSortOrder(), c.isEnabled(),
                    c.getCode() != null, c.getVersion() == null ? 0 : c.getVersion());
        }
    }

    public record AgendaItemRequest(
            @NotNull UUID categoryId,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            @NotNull FollowUp.Priority priority,
            @Size(max = 200) String projectReference,
            @NotNull AgendaItem.ProjectStatus status,
            @NotNull LocalDate relevantDate,
            @Size(max = 2000) String businessImpact,
            @Size(max = 2000) String nextAction,
            LocalDate targetDate,
            boolean includeInReport,
            UUID followUpId,
            UUID achievementId,
            UUID strategicIdeaId,
            Long version) {
    }

    public record AgendaItemResponse(
            UUID id, UUID categoryId, String title, String description, FollowUp.Priority priority,
            String projectReference, AgendaItem.ProjectStatus status, LocalDate relevantDate, String businessImpact,
            String nextAction, LocalDate targetDate, boolean includeInReport, UUID followUpId, UUID achievementId,
            UUID strategicIdeaId, UUID carriedFromId, boolean stale, Instant createdAt, Instant updatedAt, long version) {
    }

    public record CarryForwardRequest(@NotNull @Size(min = 1, max = 100) List<UUID> itemIds, @NotNull LocalDate targetDate) {
    }

    public record ImportRequest(List<UUID> followUpIds, List<UUID> achievementIds, List<UUID> strategicIdeaIds,
                                @NotNull LocalDate relevantDate) {
    }
}
