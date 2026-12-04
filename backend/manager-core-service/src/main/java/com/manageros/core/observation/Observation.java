package com.manageros.core.observation;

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
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "observations")
public class Observation extends OwnedEntity {

    public enum Sentiment { POSITIVE, NEGATIVE, NEUTRAL }

    public enum Source { MANUAL, SMART_CAPTURE, MEETING }

    @Column(name = "team_member_id", nullable = false)
    private UUID teamMemberId;

    @Column(name = "observed_on", nullable = false)
    private LocalDate observedOn;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "title_enc", nullable = false)
    private String title;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "original_text_enc", nullable = false)
    private String originalText;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "refined_text_enc")
    private String refinedText;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Sentiment sentiment;

    @Column(name = "project_reference")
    private String projectReference;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "context_enc")
    private String context;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "business_impact_enc")
    private String businessImpact;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Source source = Source.MANUAL;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "observation_categories", joinColumns = @JoinColumn(name = "observation_id"))
    @Column(name = "competency_id")
    private Set<UUID> competencyIds = new HashSet<>();

    protected Observation() {
    }

    public Observation(UUID ownerId, UUID teamMemberId, Source source) {
        super(ownerId);
        this.teamMemberId = teamMemberId;
        this.source = source;
    }

    public UUID getTeamMemberId() { return teamMemberId; }
    public void setTeamMemberId(UUID teamMemberId) { this.teamMemberId = teamMemberId; }
    public LocalDate getObservedOn() { return observedOn; }
    public void setObservedOn(LocalDate observedOn) { this.observedOn = observedOn; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getOriginalText() { return originalText; }
    public void setOriginalText(String originalText) { this.originalText = originalText; }
    public String getRefinedText() { return refinedText; }
    public void setRefinedText(String refinedText) { this.refinedText = refinedText; }
    public Sentiment getSentiment() { return sentiment; }
    public void setSentiment(Sentiment sentiment) { this.sentiment = sentiment; }
    public String getProjectReference() { return projectReference; }
    public void setProjectReference(String projectReference) { this.projectReference = projectReference; }
    public String getContext() { return context; }
    public void setContext(String context) { this.context = context; }
    public String getBusinessImpact() { return businessImpact; }
    public void setBusinessImpact(String businessImpact) { this.businessImpact = businessImpact; }
    public Source getSource() { return source; }
    public Set<UUID> getCompetencyIds() { return competencyIds; }

    public void setCompetencyIds(Set<UUID> ids) {
        competencyIds.clear();
        competencyIds.addAll(ids);
        touch();
    }
}
