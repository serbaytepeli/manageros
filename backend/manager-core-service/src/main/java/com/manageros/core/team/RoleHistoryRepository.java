package com.manageros.core.team;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleHistoryRepository extends JpaRepository<RoleHistoryEntry, UUID> {

    List<RoleHistoryEntry> findAllByTeamMemberIdAndOwnerIdOrderByEffectiveFromDescCreatedAtDesc(UUID memberId, UUID ownerId);
}
