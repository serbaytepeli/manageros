package com.manageros.core.agenda;

import com.manageros.core.common.persistence.OwnedRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AgendaItemRepository extends OwnedRepository<AgendaItem> {

    List<AgendaItem> findAllByOwnerIdAndRelevantDateBetweenOrderByRelevantDateAsc(UUID ownerId, LocalDate from, LocalDate to);

    List<AgendaItem> findAllByOwnerIdAndRelevantDateBeforeAndStatusNot(UUID ownerId, LocalDate before, AgendaItem.ProjectStatus status);

    List<AgendaItem> findAllByOwnerIdAndCarriedFromIdIn(UUID ownerId, Collection<UUID> ids);

    List<AgendaItem> findAllByOwnerIdAndIdIn(UUID ownerId, Collection<UUID> ids);

    boolean existsByOwnerIdAndCategoryId(UUID ownerId, UUID categoryId);

    long countByOwnerIdAndRelevantDateBetween(UUID ownerId, LocalDate from, LocalDate to);
}
