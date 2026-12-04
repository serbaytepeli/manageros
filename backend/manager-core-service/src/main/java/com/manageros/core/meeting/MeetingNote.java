package com.manageros.core.meeting;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import com.manageros.core.common.persistence.OwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "meeting_notes")
public class MeetingNote extends OwnedEntity {

    public enum Source { MANUAL, SMART_CAPTURE }

    @Column(name = "team_member_id")
    private UUID teamMemberId;

    @Column(name = "report_id")
    private UUID reportId;

    @Column(name = "meeting_date", nullable = false)
    private LocalDate meetingDate;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "title_enc", nullable = false)
    private String title;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "notes_enc")
    private String notes;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "employee_feedback_enc")
    private String employeeFeedback;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "manager_commitments_enc")
    private String managerCommitments;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "agreed_actions_enc")
    private String agreedActions;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Source source = Source.MANUAL;

    protected MeetingNote() {
    }

    public MeetingNote(UUID ownerId, Source source) {
        super(ownerId);
        this.source = source;
    }

    public UUID getTeamMemberId() { return teamMemberId; }
    public void setTeamMemberId(UUID v) { this.teamMemberId = v; }
    public UUID getReportId() { return reportId; }
    public void setReportId(UUID v) { this.reportId = v; }
    public LocalDate getMeetingDate() { return meetingDate; }
    public void setMeetingDate(LocalDate v) { this.meetingDate = v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { this.title = v; }
    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }
    public String getEmployeeFeedback() { return employeeFeedback; }
    public void setEmployeeFeedback(String v) { this.employeeFeedback = v; }
    public String getManagerCommitments() { return managerCommitments; }
    public void setManagerCommitments(String v) { this.managerCommitments = v; }
    public String getAgreedActions() { return agreedActions; }
    public void setAgreedActions(String v) { this.agreedActions = v; }
    public Source getSource() { return source; }
}
