package com.manageros.core.followup;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FollowUpHistoryRepository extends JpaRepository<FollowUpHistory, UUID> {

    List<FollowUpHistory> findAllByFollowUpIdAndOwnerIdOrderByCreatedAtAsc(UUID followUpId, UUID ownerId);

    List<FollowUpHistory> findAllByOwnerIdAndCreatedAtBetweenOrderByCreatedAtAsc(UUID ownerId, Instant from, Instant to);
}
