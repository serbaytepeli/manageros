package com.manageros.core.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Internal contract with the Manager AI Service (mirrors the AI service's DTOs). */
public final class AiContracts {

    private AiContracts() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProviderInfo(String provider, String model, boolean simulated, boolean external,
                               String processingDestination, String speechProvider, boolean speechAvailable,
                               boolean speechExternal, boolean speechSimulated) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(String provider, String model, Integer inputTokens, Integer outputTokens, Long latencyMs,
                        boolean simulated, BigDecimal estimatedCostUsd) {
    }

    public record RosterEntry(String alias, String role, String seniority) {
    }

    public record LabelledKey(String key, String label, String role) {
    }

    /** An open follow-up the note may refer to; {@code title} is pseudonymised and {@code key} is F1, F2 … */
    public record FollowUpRef(String key, String title, String employeeAlias, LocalDate dueDate) {
    }

    public record CaptureRequest(String language, LocalDate today, String timeZone, String text,
                                 List<RosterEntry> team, List<LabelledKey> competencies,
                                 List<LabelledKey> agendaCategories, List<FollowUpRef> openFollowUps) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProposedRecord(String type, String sourceText, String title, String description,
                                 String employeeAlias, String employeeMention, String sentiment,
                                 List<String> competencyKeys, LocalDate dueDate, String dueDateText,
                                 boolean dateAmbiguous, String priority, String projectReference,
                                 List<String> impactCategories, String agendaCategoryKey, String timeHorizon,
                                 Double confidence, List<String> clarifications, LocalDate reminderDate,
                                 String reminderTime, String reminderText, String targetFollowUpKey,
                                 List<String> candidateFollowUpKeys) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CaptureResponse(List<ProposedRecord> records, Usage usage, String promptVersion) {
    }

    public record ReportRequest(String reportType, String variant, String language, String tone, String instructions,
                                LocalDate periodStart, LocalDate periodEnd, JsonNode context) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Section(String key, String heading, String content) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReportResponse(String title, List<Section> sections, List<String> references, List<String> warnings,
                                 List<String> clarificationQuestions, Usage usage, String promptVersion) {
    }

    public record RefineRequest(String text, String instruction, String language) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RefineResponse(String text, Usage usage, String promptVersion) {
    }

    public record TranscribeRequest(String audioBase64, String mimeType, String language) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TranscribeResponse(String text, Usage usage) {
    }
}
