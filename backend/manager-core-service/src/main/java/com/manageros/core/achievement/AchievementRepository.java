package com.manageros.core.achievement;

import com.manageros.core.common.persistence.OwnedRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public interface AchievementRepository extends OwnedRepository<Achievement> {

    List<Achievement> findAllByOwnerIdOrderByAchievedOnDescCreatedAtDesc(UUID ownerId);

    List<Achievement> findAllByOwnerIdOrderByAchievedOnDescCreatedAtDesc(UUID ownerId, Pageable pageable);

    List<Achievement> findAllByOwnerIdAndAchievedOnBetweenOrderByAchievedOnAsc(UUID ownerId, LocalDate from, LocalDate to);

    List<Achievement> findAllByOwnerIdAndIdIn(UUID ownerId, Collection<UUID> ids);
}
