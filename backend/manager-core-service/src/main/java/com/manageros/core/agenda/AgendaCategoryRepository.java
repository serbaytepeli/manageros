package com.manageros.core.agenda;

import com.manageros.core.common.persistence.OwnedRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgendaCategoryRepository extends OwnedRepository<AgendaCategory> {

    List<AgendaCategory> findAllByOwnerIdOrderBySortOrderAsc(UUID ownerId);

    Optional<AgendaCategory> findByOwnerIdAndCode(UUID ownerId, String code);
}
