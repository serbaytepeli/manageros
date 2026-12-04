package com.manageros.core.report;

import com.manageros.core.common.persistence.OwnedRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

public interface ReportRepository extends OwnedRepository<Report> {

    List<Report> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    List<Report> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId, Pageable pageable);

    @Query("select r from Report r where r.ownerId = :ownerId and r.status = 'ARCHIVED' and r.updatedAt < :before")
    List<Report> findArchivedBefore(UUID ownerId, Instant before);
}
