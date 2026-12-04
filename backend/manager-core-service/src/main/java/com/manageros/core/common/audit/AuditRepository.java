package com.manageros.core.common.audit;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AuditRepository extends JpaRepository<AuditEvent, UUID> {

    List<AuditEvent> findTop200ByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    @Modifying
    @Query("update AuditEvent a set a.resourceId = null where a.ownerId = :ownerId and a.resourceId in :ids")
    int detachResources(UUID ownerId, java.util.Collection<UUID> ids);
}
