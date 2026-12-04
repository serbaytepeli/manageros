package com.manageros.core.strategy;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import com.manageros.core.common.persistence.OwnedEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "strategic_ideas")
public class StrategicIdea extends OwnedEntity {

    public enum TimeHorizon { THREE_TO_SIX_MONTHS, ONE_YEAR, ONE_TO_THREE_YEARS }

    public enum Audience { PERSONAL, TEAM, DIRECT_MANAGER, SENIOR_MANAGEMENT }

    public enum Status { IDEA, UNDER_EVALUATION, PLANNED, IN_PROGRESS, IMPLEMENTED, ARCHIVED }

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "title_enc", nullable = false)
    private String title;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "description_enc", nullable = false)
    private String description;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "current_problem_enc")
    private String currentProblem;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "current_state_enc")
    private String currentState;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "desired_state_enc")
    private String desiredState;

    @Column(name = "project_reference")
    private String projectReference;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "strategic_objective_enc")
    private String strategicObjective;

    @Enumerated(EnumType.STRING)
    @Column(name = "time_horizon", nullable = false)
    private TimeHorizon timeHorizon = TimeHorizon.ONE_YEAR;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_audience", nullable = false)
    private Audience targetAudience = Audience.DIRECT_MANAGER;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.IDEA;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "expected_benefits_enc")
    private String expectedBenefits;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "dependencies_enc")
    private String dependencies;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "risks_enc")
    private String risks;

    @Column(name = "include_in_report", nullable = false)
    private boolean includeInReport;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "strategic_idea_tags", joinColumns = @JoinColumn(name = "strategic_idea_id"))
    @Column(name = "tag")
    private Set<String> tags = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "strategic_idea_achievements", joinColumns = @JoinColumn(name = "strategic_idea_id"))
    @Column(name = "achievement_id")
    private Set<UUID> achievementIds = new HashSet<>();

    protected StrategicIdea() {
    }

    public StrategicIdea(UUID ownerId) {
        super(ownerId);
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getCurrentProblem() { return currentProblem; }
    public void setCurrentProblem(String v) { this.currentProblem = v; }
    public String getCurrentState() { return currentState; }
    public void setCurrentState(String v) { this.currentState = v; }
    public String getDesiredState() { return desiredState; }
    public void setDesiredState(String v) { this.desiredState = v; }
    public String getProjectReference() { return projectReference; }
    public void setProjectReference(String v) { this.projectReference = v; }
    public String getStrategicObjective() { return strategicObjective; }
    public void setStrategicObjective(String v) { this.strategicObjective = v; }
    public TimeHorizon getTimeHorizon() { return timeHorizon; }
    public void setTimeHorizon(TimeHorizon v) { this.timeHorizon = v; }
    public Audience getTargetAudience() { return targetAudience; }
    public void setTargetAudience(Audience v) { this.targetAudience = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { this.status = v; }
    public String getExpectedBenefits() { return expectedBenefits; }
    public void setExpectedBenefits(String v) { this.expectedBenefits = v; }
    public String getDependencies() { return dependencies; }
    public void setDependencies(String v) { this.dependencies = v; }
    public String getRisks() { return risks; }
    public void setRisks(String v) { this.risks = v; }
    public boolean isIncludeInReport() { return includeInReport; }
    public void setIncludeInReport(boolean v) { this.includeInReport = v; }
    public Set<String> getTags() { return tags; }
    public Set<UUID> getAchievementIds() { return achievementIds; }

    public void replaceTags(Set<String> newTags) {
        tags.clear();
        tags.addAll(newTags);
        touch();
    }

    public void replaceAchievements(Set<UUID> ids) {
        achievementIds.clear();
        achievementIds.addAll(ids);
        touch();
    }
}
