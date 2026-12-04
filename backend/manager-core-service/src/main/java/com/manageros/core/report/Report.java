package com.manageros.core.report;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import com.manageros.core.common.persistence.OwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "reports")
public class Report extends OwnedEntity {

    public enum Status { DRAFT, GENERATED, REVIEWED, ARCHIVED }

    @Enumerated(EnumType.STRING)
    @Column(name = "report_type", nullable = false, updatable = false)
    private ReportType reportType;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "title_enc", nullable = false)
    private String title;

    @Column(name = "team_member_id")
    private UUID teamMemberId;

    @Column(name = "strategic_idea_id")
    private UUID strategicIdeaId;

    @Column(name = "achievement_id")
    private UUID achievementId;

    @Column(name = "period_start")
    private LocalDate periodStart;

    @Column(name = "period_end")
    private LocalDate periodEnd;

    @Column(nullable = false)
    private String language;

    private String tone;

    private String variant;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "parameters_enc")
    private String parameters;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.DRAFT;

    @Column(name = "current_version", nullable = false)
    private int currentVersion;

    @Column(name = "prompt_version")
    private String promptVersion;

    @Column(name = "ai_provider")
    private String aiProvider;

    @Column(name = "ai_model")
    private String aiModel;

    @Column(nullable = false)
    private boolean simulated;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "warnings_enc")
    private String warnings;

    @Column(name = "generated_at")
    private Instant generatedAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    protected Report() {
    }

    public Report(UUID ownerId, ReportType type) {
        super(ownerId);
        this.reportType = type;
    }

    public ReportType getReportType() { return reportType; }
    public String getTitle() { return title; }
    public void setTitle(String v) { this.title = v; }
    public UUID getTeamMemberId() { return teamMemberId; }
    public void setTeamMemberId(UUID v) { this.teamMemberId = v; }
    public UUID getStrategicIdeaId() { return strategicIdeaId; }
    public void setStrategicIdeaId(UUID v) { this.strategicIdeaId = v; }
    public UUID getAchievementId() { return achievementId; }
    public void setAchievementId(UUID v) { this.achievementId = v; }
    public LocalDate getPeriodStart() { return periodStart; }
    public void setPeriodStart(LocalDate v) { this.periodStart = v; }
    public LocalDate getPeriodEnd() { return periodEnd; }
    public void setPeriodEnd(LocalDate v) { this.periodEnd = v; }
    public String getLanguage() { return language; }
    public void setLanguage(String v) { this.language = v; }
    public String getTone() { return tone; }
    public void setTone(String v) { this.tone = v; }
    public String getVariant() { return variant; }
    public void setVariant(String v) { this.variant = v; }
    public String getParameters() { return parameters; }
    public void setParameters(String v) { this.parameters = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { this.status = v; }
    public int getCurrentVersion() { return currentVersion; }
    public void setCurrentVersion(int v) { this.currentVersion = v; }
    public String getPromptVersion() { return promptVersion; }
    public void setPromptVersion(String v) { this.promptVersion = v; }
    public String getAiProvider() { return aiProvider; }
    public void setAiProvider(String v) { this.aiProvider = v; }
    public String getAiModel() { return aiModel; }
    public void setAiModel(String v) { this.aiModel = v; }
    public boolean isSimulated() { return simulated; }
    public void setSimulated(boolean v) { this.simulated = v; }
    public String getWarnings() { return warnings; }
    public void setWarnings(String v) { this.warnings = v; }
    public Instant getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(Instant v) { this.generatedAt = v; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant v) { this.reviewedAt = v; }
}
