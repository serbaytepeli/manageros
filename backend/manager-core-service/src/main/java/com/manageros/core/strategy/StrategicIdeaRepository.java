package com.manageros.core.strategy;

import com.manageros.core.common.persistence.OwnedRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface StrategicIdeaRepository extends OwnedRepository<StrategicIdea> {

    List<StrategicIdea> findAllByOwnerIdOrderByUpdatedAtDesc(UUID ownerId);

    List<StrategicIdea> findAllByOwnerIdAndIdIn(UUID ownerId, Collection<UUID> ids);
}
