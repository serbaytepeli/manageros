package com.manageros.core.notification;

import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.security.CurrentUser;
import com.manageros.core.common.time.TimeService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated, idempotent device registration. Registering the same installation twice updates the
 * existing record instead of creating duplicates (which would otherwise lead to duplicate notifications).
 */
@RestController
@RequestMapping("/api/v1/notifications/devices")
@Tag(name = "Notifications")
public class NotificationController {

    public record DeviceRequest(@NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_\\-:.]+") String installationId,
                                @NotBlank @Pattern(regexp = "ios|android|web") String platform,
                                @Size(max = 255) String pushToken) {
    }

    public record DeviceResponse(UUID id, String installationId, String platform, boolean pushEnabled,
                                 Instant createdAt, Instant lastSeenAt) {

        static DeviceResponse from(NotificationDevice d) {
            return new DeviceResponse(d.getId(), d.getInstallationId(), d.getPlatform(), d.getPushToken() != null,
                    d.getCreatedAt(), d.getLastSeenAt());
        }
    }

    private final NotificationDeviceRepository repository;
    private final TimeService time;

    public NotificationController(NotificationDeviceRepository repository, TimeService time) {
        this.repository = repository;
        this.time = time;
    }

    @PutMapping
    @Transactional
    public DeviceResponse register(@Valid @RequestBody DeviceRequest request) {
        UUID ownerId = CurrentUser.id();
        NotificationDevice device = repository.findByOwnerIdAndInstallationId(ownerId, request.installationId())
                .orElseGet(() -> new NotificationDevice(ownerId, request.installationId(), request.platform(), time.now()));
        device.setPlatform(request.platform());
        device.setPushToken(request.pushToken() == null || request.pushToken().isBlank() ? null : request.pushToken());
        device.setLastSeenAt(time.now());
        // A concurrent first registration of the same installation fails on the unique constraint (409).
        return DeviceResponse.from(repository.saveAndFlush(device));
    }

    @GetMapping
    public List<DeviceResponse> list() {
        return repository.findAllByOwnerId(CurrentUser.id()).stream().map(DeviceResponse::from).toList();
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable UUID id) {
        repository.delete(repository.findByIdAndOwnerId(id, CurrentUser.id())
                .orElseThrow(() -> NotFoundException.of("device")));
    }
}
