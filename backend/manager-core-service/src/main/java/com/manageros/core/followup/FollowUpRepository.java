package com.manageros.core.followup;

import com.manageros.core.common.persistence.OwnedRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface FollowUpRepository extends OwnedRepository<FollowUp> {

    List<FollowUp> findAllByOwnerIdAndStatusIn(UUID ownerId, Collection<FollowUp.Status> statuses);

    List<FollowUp> findAllByOwnerIdAndTeamMemberId(UUID ownerId, UUID teamMemberId);

    List<FollowUp> findAllByOwnerIdAndIdIn(UUID ownerId, Collection<UUID> ids);
}
