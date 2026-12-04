package com.manageros.core.competency;

import com.manageros.core.common.persistence.OwnedEntity;
import com.manageros.core.team.TeamMember;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Competency category. Built-in categories carry a stable {@code code} (localised on the client);
 * custom categories or renamed built-ins carry a {@code name}.
 */
@Entity
@Table(name = "competency_categories")
public class Competency extends OwnedEntity {

    @Column(updatable = false)
    private String code;

    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "applicable_role")
    private TeamMember.Role applicableRole;

    @Column(nullable = false)
    private boolean archived;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected Competency() {
    }

    public Competency(UUID ownerId, String code, String name, TeamMember.Role applicableRole, int sortOrder) {
        super(ownerId);
        this.code = code;
        this.name = name;
        this.applicableRole = applicableRole;
        this.sortOrder = sortOrder;
    }

    public boolean appliesTo(TeamMember.Role role) {
        return applicableRole == null || applicableRole == role;
    }

    public String getCode() { return code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public TeamMember.Role getApplicableRole() { return applicableRole; }
    public void setApplicableRole(TeamMember.Role applicableRole) { this.applicableRole = applicableRole; }
    public boolean isArchived() { return archived; }
    public void setArchived(boolean archived) { this.archived = archived; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
}
