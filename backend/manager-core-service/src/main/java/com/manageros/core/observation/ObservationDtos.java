package com.manageros.core.observation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ObservationDtos {

    private ObservationDtos() {
    }

    public record ObservationRequest(
            @NotNull UUID teamMemberId,
            @NotNull LocalDate observedOn,
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 8000) String originalText,
            @Size(max = 8000) String refinedText,
            @NotNull Observation.Sentiment sentiment,
            @Size(max = 20) Set<UUID> competencyIds,
            @Size(max = 200) String projectReference,
            @Size(max = 4000) String context,
            @Size(max = 4000) String businessImpact,
            Long version) {
    }

    public record ObservationResponse(
            UUID id, UUID teamMemberId, String teamMemberName, LocalDate observedOn, String title,
            String originalText, String refinedText, Observation.Sentiment sentiment, Set<UUID> competencyIds,
            String projectReference, String context, String businessImpact, Observation.Source source,
            Instant createdAt, Instant updatedAt, long version) {

        public static ObservationResponse from(Observation o, String memberName) {
            return new ObservationResponse(o.getId(), o.getTeamMemberId(), memberName, o.getObservedOn(), o.getTitle(),
                    o.getOriginalText(), o.getRefinedText(), o.getSentiment(), Set.copyOf(o.getCompetencyIds()),
                    o.getProjectReference(), o.getContext(), o.getBusinessImpact(), o.getSource(), o.getCreatedAt(),
                    o.getUpdatedAt(), o.getVersion() == null ? 0 : o.getVersion());
        }
    }

    /** Deterministic indicators describing observation coverage — never employee performance. */
    public record CoverageResponse(
            UUID teamMemberId, LocalDate periodStart, LocalDate periodEnd, int totalObservations,
            List<MonthCount> monthlyDistribution, Map<Observation.Sentiment, Integer> sentimentDistribution,
            List<CompetencyCount> competencyCoverage, List<UUID> uncoveredCompetencyIds,
            LocalDate mostRecentObservation, List<String> limitedCoverageMonths, boolean potentialRecencyBias,
            boolean unevenCoverage, boolean insufficientData, List<String> warnings) {
    }

    public record MonthCount(String month, int count) {
    }

    public record CompetencyCount(UUID competencyId, int count) {
    }
}
