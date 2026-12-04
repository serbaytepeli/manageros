package com.manageros.core.agenda;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import com.manageros.core.common.persistence.OwnedEntity;
import com.manageros.core.followup.FollowUp;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "agenda_items")
public class AgendaItem extends OwnedEntity {

    public enum ProjectStatus { NOT_STARTED, IN_PROGRESS, ON_TRACK, AT_RISK, DELAYED, COMPLETED }

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "title_enc", nullable = false)
    private String title;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "description_enc")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FollowUp.Priority priority = FollowUp.Priority.NORMAL;

    @Column(name = "project_reference")
    private String projectReference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProjectStatus status = ProjectStatus.IN_PROGRESS;

    @Column(name = "relevant_date", nullable = false)
    private LocalDate relevantDate;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "business_impact_enc")
    private String businessImpact;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "next_action_enc")
    private String nextAction;

    @Column(name = "target_date")
    private LocalDate targetDate;

    @Column(name = "include_in_report", nullable = false)
    private boolean includeInReport = true;

    @Column(name = "follow_up_id")
    private UUID followUpId;

    @Column(name = "achievement_id")
    private UUID achievementId;

    @Column(name = "strategic_idea_id")
    private UUID strategicIdeaId;

    @Column(name = "carried_from_id")
    private UUID carriedFromId;

    protected AgendaItem() {
    }

    public AgendaItem(UUID ownerId) {
        super(ownerId);
    }

    public boolean isResolved() {
        return status == ProjectStatus.COMPLETED;
    }

    public UUID getCategoryId() { return categoryId; }
    public void setCategoryId(UUID v) { this.categoryId = v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { this.title = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public FollowUp.Priority getPriority() { return priority; }
    public void setPriority(FollowUp.Priority v) { this.priority = v; }
    public String getProjectReference() { return projectReference; }
    public void setProjectReference(String v) { this.projectReference = v; }
    public ProjectStatus getStatus() { return status; }
    public void setStatus(ProjectStatus v) { this.status = v; }
    public LocalDate getRelevantDate() { return relevantDate; }
    public void setRelevantDate(LocalDate v) { this.relevantDate = v; }
    public String getBusinessImpact() { return businessImpact; }
    public void setBusinessImpact(String v) { this.businessImpact = v; }
    public String getNextAction() { return nextAction; }
    public void setNextAction(String v) { this.nextAction = v; }
    public LocalDate getTargetDate() { return targetDate; }
    public void setTargetDate(LocalDate v) { this.targetDate = v; }
    public boolean isIncludeInReport() { return includeInReport; }
    public void setIncludeInReport(boolean v) { this.includeInReport = v; }
    public UUID getFollowUpId() { return followUpId; }
    public void setFollowUpId(UUID v) { this.followUpId = v; }
    public UUID getAchievementId() { return achievementId; }
    public void setAchievementId(UUID v) { this.achievementId = v; }
    public UUID getStrategicIdeaId() { return strategicIdeaId; }
    public void setStrategicIdeaId(UUID v) { this.strategicIdeaId = v; }
    public UUID getCarriedFromId() { return carriedFromId; }
    public void setCarriedFromId(UUID v) { this.carriedFromId = v; }
}
