package com.manageros.core.team;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "team_member_role_history")
public class RoleHistoryEntry {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "team_member_id", nullable = false)
    private UUID teamMemberId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TeamMember.Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TeamMember.Seniority seniority;

    @Column(name = "custom_title")
    private String customTitle;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RoleHistoryEntry() {
    }

    public RoleHistoryEntry(TeamMember member, LocalDate effectiveFrom, Instant now) {
        this.id = UUID.randomUUID();
        this.ownerId = member.getOwnerId();
        this.teamMemberId = member.getId();
        this.role = member.getRole();
        this.seniority = member.getSeniority();
        this.customTitle = member.getCustomTitle();
        this.effectiveFrom = effectiveFrom;
        this.createdAt = now;
    }

    public TeamMember.Role getRole() { return role; }
    public TeamMember.Seniority getSeniority() { return seniority; }
    public String getCustomTitle() { return customTitle; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public Instant getCreatedAt() { return createdAt; }
}
