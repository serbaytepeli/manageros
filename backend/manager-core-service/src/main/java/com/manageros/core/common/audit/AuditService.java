package com.manageros.core.common.audit;

import com.manageros.core.common.time.TimeService;
import java.util.Collection;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private final AuditRepository repository;
    private final TimeService time;

    public AuditService(AuditRepository repository, TimeService time) {
        this.repository = repository;
        this.time = time;
    }

    @Transactional
    public void record(UUID ownerId, String eventType, String resourceType, UUID resourceId) {
        repository.save(new AuditEvent(ownerId, eventType, resourceType, resourceId, time.now()));
    }

    /** Removes references to permanently deleted personal-data records from the audit trail. */
    @Transactional
    public void detach(UUID ownerId, Collection<UUID> resourceIds) {
        if (!resourceIds.isEmpty()) {
            repository.detachResources(ownerId, resourceIds);
        }
    }
}
