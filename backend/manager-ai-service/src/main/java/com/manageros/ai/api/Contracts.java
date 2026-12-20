package com.manageros.ai.api;

import tools.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Internal contract between the core service and the AI service. Mirrors {@code AiContracts} in the core. */
public final class Contracts {

    private Contracts() {
    }

    public record ProviderInfo(String provider, String model, boolean simulated, boolean external,
                               String processingDestination, String speechProvider, boolean speechAvailable,
                               boolean speechExternal, boolean speechSimulated, List<String> promptVersions) {
    }

    public record Usage(String provider, String model, Integer inputTokens, Integer outputTokens, Long latencyMs,
                        boolean simulated, BigDecimal estimatedCostUsd) {
    }

    public record RosterEntry(@NotBlank @Size(max = 40) String alias, String role, String seniority) {
    }

    public record LabelledKey(@NotBlank @Size(max = 20) String key, @Size(max = 200) String label, String role) {
    }

    /**
     * An open follow-up the note may refer to ("... tamamlandı", "... pazartesiye ötele"). {@code title} is
     * pseudonymised by the core; {@code key} (F1, F2 …) is the only way the AI may point at it.
     */
    public record FollowUpRef(@NotBlank @Size(max = 20) String key, @Size(max = 300) String title,
                              @Size(max = 40) String employeeAlias, LocalDate dueDate) {
    }

    public record CaptureRequest(
            @Pattern(regexp = "tr|en") String language,
            @NotNull LocalDate today,
            String timeZone,
            @NotBlank @Size(max = 12000) String text,
            @Valid @Size(max = 500) List<RosterEntry> team,
            @Valid @Size(max = 500) List<LabelledKey> competencies,
            @Valid @Size(max = 50) List<LabelledKey> agendaCategories,
            @Valid @Size(max = 100) List<FollowUpRef> openFollowUps) {

        public List<FollowUpRef> followUpsOrEmpty() {
            return openFollowUps == null ? List.of() : openFollowUps;
        }

        public List<RosterEntry> teamOrEmpty() {
            return team == null ? List.of() : team;
        }

        public List<LabelledKey> competenciesOrEmpty() {
            return competencies == null ? List.of() : competencies;
        }

        public List<LabelledKey> categoriesOrEmpty() {
            return agendaCategories == null ? List.of() : agendaCategories;
        }

        public String lang() {
            return "en".equals(language) ? "en" : "tr";
        }
    }

    /**
     * One proposed record. {@code reminderDate}/{@code reminderTime} are a wall-clock reminder in the request's
     * time zone (the core converts it to an instant); both are null unless the manager explicitly asked for a
     * reminder with a concrete time. {@code targetFollowUpKey} / {@code candidateFollowUpKeys} refer to
     * {@link CaptureRequest#openFollowUps()} for COMPLETE_FOLLOW_UP and RESCHEDULE_FOLLOW_UP.
     */
    public record ProposedRecord(String type, String sourceText, String title, String description,
                                 String employeeAlias, String employeeMention, String sentiment,
                                 List<String> competencyKeys, LocalDate dueDate, String dueDateText,
                                 boolean dateAmbiguous, String priority, String projectReference,
                                 List<String> impactCategories, String agendaCategoryKey, String timeHorizon,
                                 Double confidence, List<String> clarifications, LocalDate reminderDate,
                                 String reminderTime, String reminderText, String targetFollowUpKey,
                                 List<String> candidateFollowUpKeys) {
    }

    public record CaptureResponse(List<ProposedRecord> records, Usage usage, String promptVersion) {
    }

    public record ReportRequest(
            @NotBlank String reportType,
            String variant,
            @Pattern(regexp = "tr|en") String language,
            String tone,
            @Size(max = 2000) String instructions,
            LocalDate periodStart,
            LocalDate periodEnd,
            @NotNull JsonNode context) {

        public String lang() {
            return "en".equals(language) ? "en" : "tr";
        }
    }

    public record Section(String key, String heading, String content) {
    }

    public record ReportResponse(String title, List<Section> sections, List<String> references, List<String> warnings,
                                 List<String> clarificationQuestions, Usage usage, String promptVersion) {
    }

    public record RefineRequest(@NotBlank @Size(max = 20000) String text, @NotBlank @Size(max = 40) String instruction,
                                @Pattern(regexp = "tr|en") String language) {

        public String lang() {
            return "en".equals(language) ? "en" : "tr";
        }
    }

    public record RefineResponse(String text, Usage usage, String promptVersion) {
    }

    public record TranscribeRequest(@NotBlank String audioBase64, @NotBlank String mimeType,
                                    @Pattern(regexp = "tr|en") String language) {
    }

    public record TranscribeResponse(String text, Usage usage) {
    }
}
