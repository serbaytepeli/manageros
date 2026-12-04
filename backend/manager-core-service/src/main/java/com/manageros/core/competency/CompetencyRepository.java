package com.manageros.core.competency;

import com.manageros.core.common.persistence.OwnedRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface CompetencyRepository extends OwnedRepository<Competency> {

    List<Competency> findAllByOwnerIdOrderBySortOrderAsc(UUID ownerId);

    List<Competency> findAllByOwnerIdAndIdIn(UUID ownerId, Collection<UUID> ids);
}
