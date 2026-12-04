package com.manageros.core.strategy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

public final class StrategyDtos {

    private StrategyDtos() {
    }

    public record StrategicIdeaRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 8000) String description,
            @Size(max = 4000) String currentProblem,
            @Size(max = 4000) String currentState,
            @Size(max = 4000) String desiredState,
            @Size(max = 200) String projectReference,
            @Size(max = 2000) String strategicObjective,
            @NotNull StrategicIdea.TimeHorizon timeHorizon,
            @NotNull StrategicIdea.Audience targetAudience,
            StrategicIdea.Status status,
            @Size(max = 4000) String expectedBenefits,
            @Size(max = 4000) String dependencies,
            @Size(max = 4000) String risks,
            @Size(max = 15) Set<@NotBlank @Size(max = 40) String> tags,
            @Size(max = 50) Set<UUID> achievementIds,
            boolean includeInReport,
            Long version) {
    }

    public record StrategicIdeaResponse(
            UUID id, String title, String description, String currentProblem, String currentState,
            String desiredState, String projectReference, String strategicObjective,
            StrategicIdea.TimeHorizon timeHorizon, StrategicIdea.Audience targetAudience, StrategicIdea.Status status,
            String expectedBenefits, String dependencies, String risks, Set<String> tags, Set<UUID> achievementIds,
            boolean includeInReport, Instant createdAt, Instant updatedAt, long version) {

        public static StrategicIdeaResponse from(StrategicIdea i) {
            return new StrategicIdeaResponse(i.getId(), i.getTitle(), i.getDescription(), i.getCurrentProblem(),
                    i.getCurrentState(), i.getDesiredState(), i.getProjectReference(), i.getStrategicObjective(),
                    i.getTimeHorizon(), i.getTargetAudience(), i.getStatus(), i.getExpectedBenefits(),
                    i.getDependencies(), i.getRisks(), Set.copyOf(i.getTags()), Set.copyOf(i.getAchievementIds()),
                    i.isIncludeInReport(), i.getCreatedAt(), i.getUpdatedAt(), i.getVersion() == null ? 0 : i.getVersion());
        }
    }

    /** Explicit confirmation is required; expected benefits are never copied as achieved results. */
    public record ConvertToAchievementRequest(
            @NotBlank @Pattern(regexp = "CONFIRM") String confirmation,
            @NotNull LocalDate achievedOn,
            @Size(max = 4000) String actualResult) {
    }
}
