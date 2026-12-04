package com.manageros.core.capture;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface CaptureDraftRepository extends JpaRepository<CaptureDraft, UUID> {

    Optional<CaptureDraft> findByIdAndOwnerId(UUID id, UUID ownerId);

    List<CaptureDraft> findAllByOwnerId(UUID ownerId);

    @Modifying
    @Query("delete from CaptureDraft d where d.expiresAt < :now or (d.status <> 'PENDING_REVIEW' and d.createdAt < :before)")
    int purge(Instant now, Instant before);
}
