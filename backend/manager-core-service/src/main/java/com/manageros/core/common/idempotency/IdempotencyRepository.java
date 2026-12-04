package com.manageros.core.common.idempotency;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface IdempotencyRepository extends JpaRepository<IdempotencyRecord, IdempotencyRecord.Key> {

    Optional<IdempotencyRecord> findByOwnerIdAndIdempotencyKey(UUID ownerId, String key);

    @Modifying
    @Query("delete from IdempotencyRecord r where r.createdAt < :before")
    int purgeOlderThan(Instant before);
}
