package com.manageros.core.agenda;

import com.manageros.core.common.persistence.OwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "agenda_categories")
public class AgendaCategory extends OwnedEntity {

    @Column(updatable = false)
    private String code;

    private String name;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(nullable = false)
    private boolean enabled = true;

    protected AgendaCategory() {
    }

    public AgendaCategory(UUID ownerId, String code, String name, int sortOrder, boolean enabled) {
        super(ownerId);
        this.code = code;
        this.name = name;
        this.sortOrder = sortOrder;
        this.enabled = enabled;
    }

    public String getCode() { return code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
}
