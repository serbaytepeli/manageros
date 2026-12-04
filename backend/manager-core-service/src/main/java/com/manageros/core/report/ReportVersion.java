package com.manageros.core.report;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "report_versions")
public class ReportVersion {

    public enum Origin { GENERATED, REGENERATED, EDITED, REFINED, MANUAL }

    @Id
    private UUID id;

    @Column(name = "report_id", nullable = false)
    private UUID reportId;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "content_enc", nullable = false)
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Origin origin;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ReportVersion() {
    }

    public ReportVersion(UUID reportId, int versionNumber, String content, Origin origin, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.reportId = reportId;
        this.versionNumber = versionNumber;
        this.content = content;
        this.origin = origin;
        this.createdAt = createdAt;
    }

    public UUID getReportId() { return reportId; }
    public int getVersionNumber() { return versionNumber; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public Origin getOrigin() { return origin; }
    public Instant getCreatedAt() { return createdAt; }
}
