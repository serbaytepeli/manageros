package com.manageros.core.report;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.UUID;

@Entity
@Table(name = "report_source_references")
@IdClass(ReportSourceReference.Key.class)
public class ReportSourceReference {

    public enum SourceType { OBSERVATION, MEETING_NOTE, FOLLOW_UP, AGENDA_ITEM, ACHIEVEMENT, STRATEGIC_IDEA }

    @Id
    @Column(name = "report_id")
    private UUID reportId;

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "source_type")
    private SourceType sourceType;

    @Id
    @Column(name = "source_id")
    private UUID sourceId;

    protected ReportSourceReference() {
    }

    public ReportSourceReference(UUID reportId, SourceType sourceType, UUID sourceId) {
        this.reportId = reportId;
        this.sourceType = sourceType;
        this.sourceId = sourceId;
    }

    public UUID getReportId() { return reportId; }
    public SourceType getSourceType() { return sourceType; }
    public UUID getSourceId() { return sourceId; }

    public record Key(UUID reportId, SourceType sourceType, UUID sourceId) implements Serializable {
        public Key() {
            this(null, null, null);
        }
    }
}
