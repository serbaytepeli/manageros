package com.manageros.core.observation;

import com.manageros.core.common.persistence.OwnedRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

public interface ObservationRepository extends OwnedRepository<Observation> {

    @Query("""
            select o from Observation o
            where o.ownerId = :ownerId
              and (:memberId is null or o.teamMemberId = :memberId)
              and o.observedOn >= :from and o.observedOn <= :to
            order by o.observedOn desc, o.createdAt desc
            """)
    List<Observation> search(UUID ownerId, UUID memberId, LocalDate from, LocalDate to);

    List<Observation> findAllByOwnerIdAndIdIn(UUID ownerId, Collection<UUID> ids);

    List<Observation> findAllByOwnerIdOrderByObservedOnDescCreatedAtDesc(UUID ownerId, Pageable pageable);

    List<Observation> findAllByOwnerIdAndTeamMemberId(UUID ownerId, UUID memberId);

    @Query("select o.teamMemberId, max(o.observedOn) from Observation o where o.ownerId = :ownerId group by o.teamMemberId")
    List<Object[]> lastObservationDates(UUID ownerId);
}
