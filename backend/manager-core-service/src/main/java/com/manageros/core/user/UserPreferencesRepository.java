package com.manageros.core.user;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserPreferencesRepository extends JpaRepository<UserPreferences, UUID> {

    List<UserPreferences> findAllByArchivedMemberRetentionDaysIsNotNullOrReportRetentionDaysIsNotNull();
}
