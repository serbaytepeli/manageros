package com.manageros.core.usage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiUsageRepository extends JpaRepository<AiUsageRecord, UUID> {

    long countByOwnerIdAndCreatedAtAfter(UUID ownerId, Instant after);

    List<AiUsageRecord> findAllByOwnerIdAndCreatedAtAfterOrderByCreatedAtDesc(UUID ownerId, Instant after);
}
