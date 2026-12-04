package com.manageros.core.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A device installation that schedules local reminders (and may later receive push notifications). */
@Entity
@Table(name = "notification_devices")
public class NotificationDevice {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "installation_id", nullable = false)
    private String installationId;

    @Column(nullable = false)
    private String platform;

    @Column(name = "push_token")
    private String pushToken;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    protected NotificationDevice() {
    }

    public NotificationDevice(UUID ownerId, String installationId, String platform, Instant now) {
        this.id = UUID.randomUUID();
        this.ownerId = ownerId;
        this.installationId = installationId;
        this.platform = platform;
        this.createdAt = now;
        this.lastSeenAt = now;
    }

    public UUID getId() { return id; }
    public String getInstallationId() { return installationId; }
    public String getPlatform() { return platform; }
    public void setPlatform(String platform) { this.platform = platform; }
    public String getPushToken() { return pushToken; }
    public void setPushToken(String pushToken) { this.pushToken = pushToken; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }
}
