package com.manageros.core.report;

import com.manageros.core.strategy.StrategicIdea;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ReportDtos {

    private ReportDtos() {
    }

    public static final List<String> ACHIEVEMENT_FORMATS = List.of("AGENDA_ENTRY", "EXECUTIVE_SUMMARY", "EMAIL_DRAFT",
            "VERBAL_15S", "VERBAL_30S", "VERBAL_60S", "PRESENTATION_2MIN", "SLIDE_BULLETS", "SELF_EVALUATION",
            "LEADERSHIP_SUMMARY", "BUSINESS_IMPACT_REPORT");

    public static final List<String> STRATEGY_MODES = List.of("VISION_BUILDER", "OPPORTUNITY_FINDER",
            "STRATEGY_CHALLENGER", "ROADMAP_BUILDER", "EXECUTIVE_PITCH");

    public record GenerateReportRequest(
            @NotNull ReportType reportType,
            UUID teamMemberId,
            UUID strategicIdeaId,
            UUID achievementId,
            LocalDate periodStart,
            LocalDate periodEnd,
            @Pattern(regexp = "tr|en") String language,
            @Pattern(regexp = "BALANCED_CONSTRUCTIVE|DIRECT_EXPECTATION|SUPPORTIVE_MOTIVATIONAL|CONCISE_PROFESSIONAL") String tone,
            @Size(max = 40) String variant,
            @Size(max = 2000) String instructions,
            @Size(max = 300) List<UUID> observationIds,
            @Size(max = 100) List<UUID> followUpIds,
            @Size(max = 100) List<UUID> achievementIds,
            @Size(max = 50) List<UUID> strategicIdeaIds,
            StrategicIdea.TimeHorizon timeHorizon,
            StrategicIdea.Audience targetAudience) {
    }

    public record ManualReportRequest(@NotNull ReportType reportType, @NotBlank @Size(max = 200) String title,
                                      @NotBlank @Size(max = 60000) String content, UUID teamMemberId,
                                      UUID strategicIdeaId, LocalDate periodStart, LocalDate periodEnd,
                                      @Pattern(regexp = "tr|en") String language) {
    }

    public record UpdateContentRequest(@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 60000) String content,
                                       @Pattern(regexp = "EDITED|REFINED") String origin, Long version) {
    }

    public record RefineReportRequest(@NotBlank @Pattern(regexp = com.manageros.core.ai.AiController.REFINE_INSTRUCTIONS) String instruction,
                                      @Size(max = 12000) String text) {
    }

    public record ReferenceResponse(ReportSourceReference.SourceType sourceType, UUID sourceId, String label,
                                    LocalDate date) {
    }

    public record VersionSummary(int versionNumber, ReportVersion.Origin origin, Instant createdAt) {
    }

    public record VersionResponse(int versionNumber, ReportVersion.Origin origin, String content, Instant createdAt) {
    }

    public record ReportSummary(UUID id, ReportType reportType, String title, UUID teamMemberId, String teamMemberName,
                                UUID strategicIdeaId, UUID achievementId, LocalDate periodStart, LocalDate periodEnd,
                                String language, String tone, String variant, Report.Status status, int currentVersion,
                                boolean aiGenerated, boolean simulated, Instant generatedAt, Instant reviewedAt,
                                Instant createdAt, Instant updatedAt, long version) {
    }

    public record ReportResponse(ReportSummary summary, String content, List<String> warnings,
                                 List<ReferenceResponse> references, List<VersionSummary> versions,
                                 String promptVersion, String aiProvider, String aiModel,
                                 boolean requiresReviewBeforeSharing) {
    }

    public record ExportResponse(String format, String fileName, String content) {
    }

    public record RefineReportResponse(String original, String refined, boolean simulated) {
    }
}
