package com.manageros.core.report;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Narrow read-only view of reports for other modules (avoids circular dependencies). */
@Service
public class ReportLookup {

    private final ReportRepository repository;

    public ReportLookup(ReportRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public boolean exists(UUID ownerId, UUID id) {
        return repository.existsByIdAndOwnerId(id, ownerId);
    }
}
