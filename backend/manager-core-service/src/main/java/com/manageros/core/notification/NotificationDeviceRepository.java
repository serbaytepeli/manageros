package com.manageros.core.notification;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationDeviceRepository extends JpaRepository<NotificationDevice, UUID> {

    Optional<NotificationDevice> findByOwnerIdAndInstallationId(UUID ownerId, String installationId);

    List<NotificationDevice> findAllByOwnerId(UUID ownerId);

    Optional<NotificationDevice> findByIdAndOwnerId(UUID id, UUID ownerId);
}
