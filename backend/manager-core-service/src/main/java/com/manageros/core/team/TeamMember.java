package com.manageros.core.team;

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
@Table(name = "team_members")
public class TeamMember extends OwnedEntity {

    public enum Role { SOFTWARE_DEVELOPER, BUSINESS_ANALYST }

    public enum Seniority { JUNIOR, MID, SENIOR, LEAD }

    public enum Status { ACTIVE, ARCHIVED }

    @Column(name = "first_name", nullable = false)
    private String firstName;

    @Column(name = "last_name", nullable = false)
    private String lastName;

    @Column(name = "display_name")
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Seniority seniority;

    @Column(name = "custom_title")
    private String customTitle;

    @Column(name = "joined_on")
    private LocalDate joinedOn;

    @Column(name = "left_on")
    private LocalDate leftOn;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "profile_notes_enc")
    private String profileNotes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.ACTIVE;

    @Column(name = "archived_at")
    private Instant archivedAt;

    protected TeamMember() {
    }

    public TeamMember(UUID ownerId) {
        super(ownerId);
    }

    public String fullName() {
        return firstName + " " + lastName;
    }

    public String preferredName() {
        return displayName != null && !displayName.isBlank() ? displayName : fullName();
    }

    public void archive(Instant now, LocalDate leftOn) {
        this.status = Status.ARCHIVED;
        this.archivedAt = now;
        if (this.leftOn == null) {
            this.leftOn = leftOn;
        }
    }

    public void restore() {
        this.status = Status.ACTIVE;
        this.archivedAt = null;
        this.leftOn = null;
    }

    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }
    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public Seniority getSeniority() { return seniority; }
    public void setSeniority(Seniority seniority) { this.seniority = seniority; }
    public String getCustomTitle() { return customTitle; }
    public void setCustomTitle(String customTitle) { this.customTitle = customTitle; }
    public LocalDate getJoinedOn() { return joinedOn; }
    public void setJoinedOn(LocalDate joinedOn) { this.joinedOn = joinedOn; }
    public LocalDate getLeftOn() { return leftOn; }
    public void setLeftOn(LocalDate leftOn) { this.leftOn = leftOn; }
    public String getProfileNotes() { return profileNotes; }
    public void setProfileNotes(String profileNotes) { this.profileNotes = profileNotes; }
    public Status getStatus() { return status; }
    public Instant getArchivedAt() { return archivedAt; }
}
