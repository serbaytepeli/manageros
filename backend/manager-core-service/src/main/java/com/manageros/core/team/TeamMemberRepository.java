package com.manageros.core.team;

import com.manageros.core.common.persistence.OwnedRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;

public interface TeamMemberRepository extends OwnedRepository<TeamMember> {

    List<TeamMember> findAllByOwnerIdAndStatus(UUID ownerId, TeamMember.Status status);

    long countByOwnerIdAndStatus(UUID ownerId, TeamMember.Status status);

    List<TeamMember> findAllByOwnerIdAndIdIn(UUID ownerId, Collection<UUID> ids);

    @Query("select m from TeamMember m where m.ownerId = :ownerId and m.status = 'ARCHIVED' and m.archivedAt < :before")
    List<TeamMember> findArchivedBefore(UUID ownerId, Instant before);
}
