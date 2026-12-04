package com.manageros.core.achievement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class AchievementDtos {

    private AchievementDtos() {
    }

    public record MetricDto(@NotBlank @Size(max = 120) String name, @NotBlank @Size(max = 60) String value,
                            @Size(max = 40) String unit) {
    }

    public record AchievementRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 8000) String description,
            @NotNull LocalDate achievedOn,
            @Size(max = 200) String projectReference,
            @Size(max = 4000) String problem,
            @Size(max = 4000) String challenges,
            @Size(max = 4000) String actions,
            @Size(max = 4000) String teamContribution,
            @Size(max = 4000) String managerContribution,
            @Size(max = 4000) String result,
            @Size(max = 4000) String evidence,
            Set<Achievement.ImpactCategory> impactCategories,
            @Valid @Size(max = 20) List<MetricDto> metrics,
            @Size(max = 50) Set<UUID> teamMemberIds,
            boolean includeInReport,
            Long version) {
    }

    public record AchievementResponse(
            UUID id, String title, String description, LocalDate achievedOn, String projectReference, String problem,
            String challenges, String actions, String teamContribution, String managerContribution, String result,
            String evidence, Set<Achievement.ImpactCategory> impactCategories, List<MetricDto> metrics,
            Set<UUID> teamMemberIds, UUID sourceStrategicIdeaId, boolean includeInReport, List<String> missingInformation,
            Instant createdAt, Instant updatedAt, long version) {

        public static AchievementResponse from(Achievement a) {
            return new AchievementResponse(a.getId(), a.getTitle(), a.getDescription(), a.getAchievedOn(),
                    a.getProjectReference(), a.getProblem(), a.getChallenges(), a.getActions(), a.getTeamContribution(),
                    a.getManagerContribution(), a.getResult(), a.getEvidence(), Set.copyOf(a.getImpactCategories()),
                    a.getMetrics().stream().map(m -> new MetricDto(m.getName(), m.getValue(), m.getUnit())).toList(),
                    Set.copyOf(a.getTeamMemberIds()), a.getSourceStrategicIdeaId(), a.isIncludeInReport(),
                    AchievementCompleteness.missing(a), a.getCreatedAt(), a.getUpdatedAt(),
                    a.getVersion() == null ? 0 : a.getVersion());
        }
    }
}
