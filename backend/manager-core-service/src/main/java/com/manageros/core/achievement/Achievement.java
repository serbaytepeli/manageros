package com.manageros.core.achievement;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import com.manageros.core.common.persistence.OwnedEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "achievements")
public class Achievement extends OwnedEntity {

    public enum ImpactCategory {
        OPERATIONAL_EFFICIENCY, COST_REDUCTION, REVENUE_CONTRIBUTION, CUSTOMER_EXPERIENCE, STAKEHOLDER_SATISFACTION,
        DELIVERY_SPEED, RISK_REDUCTION, REGULATORY_COMPLIANCE, TECHNICAL_IMPROVEMENT, INNOVATION,
        ENGINEERING_PRODUCTIVITY, TEAM_DEVELOPMENT, STRATEGIC_TRANSFORMATION
    }

    @Embeddable
    public static class Metric {

        @Column(nullable = false)
        private String name;

        @Column(name = "metric_value", nullable = false)
        private String value;

        private String unit;

        protected Metric() {
        }

        public Metric(String name, String value, String unit) {
            this.name = name;
            this.value = value;
            this.unit = unit;
        }

        public String getName() { return name; }
        public String getValue() { return value; }
        public String getUnit() { return unit; }
    }

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "title_enc", nullable = false)
    private String title;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "description_enc", nullable = false)
    private String description;

    @Column(name = "achieved_on", nullable = false)
    private LocalDate achievedOn;

    @Column(name = "project_reference")
    private String projectReference;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "problem_enc")
    private String problem;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "challenges_enc")
    private String challenges;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "actions_enc")
    private String actions;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "team_contribution_enc")
    private String teamContribution;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "manager_contribution_enc")
    private String managerContribution;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "result_enc")
    private String result;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "evidence_enc")
    private String evidence;

    @Column(name = "source_strategic_idea_id")
    private UUID sourceStrategicIdeaId;

    @Column(name = "include_in_report", nullable = false)
    private boolean includeInReport;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "achievement_impact_categories", joinColumns = @JoinColumn(name = "achievement_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "category")
    private Set<ImpactCategory> impactCategories = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "achievement_metrics", joinColumns = @JoinColumn(name = "achievement_id"))
    @OrderColumn(name = "position")
    private List<Metric> metrics = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "achievement_members", joinColumns = @JoinColumn(name = "achievement_id"))
    @Column(name = "team_member_id")
    private Set<UUID> teamMemberIds = new HashSet<>();

    protected Achievement() {
    }

    public Achievement(UUID ownerId) {
        super(ownerId);
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public LocalDate getAchievedOn() { return achievedOn; }
    public void setAchievedOn(LocalDate achievedOn) { this.achievedOn = achievedOn; }
    public String getProjectReference() { return projectReference; }
    public void setProjectReference(String projectReference) { this.projectReference = projectReference; }
    public String getProblem() { return problem; }
    public void setProblem(String problem) { this.problem = problem; }
    public String getChallenges() { return challenges; }
    public void setChallenges(String challenges) { this.challenges = challenges; }
    public String getActions() { return actions; }
    public void setActions(String actions) { this.actions = actions; }
    public String getTeamContribution() { return teamContribution; }
    public void setTeamContribution(String teamContribution) { this.teamContribution = teamContribution; }
    public String getManagerContribution() { return managerContribution; }
    public void setManagerContribution(String managerContribution) { this.managerContribution = managerContribution; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
    public String getEvidence() { return evidence; }
    public void setEvidence(String evidence) { this.evidence = evidence; }
    public UUID getSourceStrategicIdeaId() { return sourceStrategicIdeaId; }
    public void setSourceStrategicIdeaId(UUID id) { this.sourceStrategicIdeaId = id; }
    public boolean isIncludeInReport() { return includeInReport; }
    public void setIncludeInReport(boolean includeInReport) { this.includeInReport = includeInReport; }
    public Set<ImpactCategory> getImpactCategories() { return impactCategories; }
    public List<Metric> getMetrics() { return metrics; }
    public Set<UUID> getTeamMemberIds() { return teamMemberIds; }

    public void replaceCollections(Set<ImpactCategory> categories, List<Metric> newMetrics, Set<UUID> members) {
        impactCategories.clear();
        impactCategories.addAll(categories);
        metrics.clear();
        metrics.addAll(newMetrics);
        teamMemberIds.clear();
        teamMemberIds.addAll(members);
        touch();
    }
}
