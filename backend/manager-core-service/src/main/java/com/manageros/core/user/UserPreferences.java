package com.manageros.core.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "user_preferences")
public class UserPreferences {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false)
    private String language = "tr";

    @Column(name = "time_zone", nullable = false)
    private String timeZone = "Europe/Istanbul";

    @Column(nullable = false)
    private String theme = "SYSTEM";

    @Column(name = "ai_enabled", nullable = false)
    private boolean aiEnabled = true;

    @Column(name = "external_ai_consent_at")
    private Instant externalAiConsentAt;

    @Column(name = "notification_privacy", nullable = false)
    private String notificationPrivacy = "GENERIC";

    @Column(name = "briefing_enabled", nullable = false)
    private boolean briefingEnabled = true;

    @Column(name = "briefing_time", nullable = false)
    private LocalTime briefingTime = LocalTime.of(8, 30);

    @Column(name = "briefing_weekdays", nullable = false)
    private String briefingWeekdays = "1,2,3,4,5";

    @Column(name = "weekly_reminder_enabled", nullable = false)
    private boolean weeklyReminderEnabled = true;

    @Column(name = "weekly_reminder_day", nullable = false)
    private short weeklyReminderDay = 5;

    @Column(name = "weekly_reminder_time", nullable = false)
    private LocalTime weeklyReminderTime = LocalTime.of(15, 0);

    @Column(name = "default_reminder_time", nullable = false)
    private LocalTime defaultReminderTime = LocalTime.of(9, 0);

    @Column(name = "archived_member_retention_days")
    private Integer archivedMemberRetentionDays;

    @Column(name = "report_retention_days")
    private Integer reportRetentionDays;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    protected UserPreferences() {
    }

    public UserPreferences(UUID userId, String language, String timeZone) {
        this.userId = userId;
        this.language = language;
        this.timeZone = timeZone;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public UUID getUserId() { return userId; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public String getTimeZone() { return timeZone; }
    public void setTimeZone(String timeZone) { this.timeZone = timeZone; }
    public String getTheme() { return theme; }
    public void setTheme(String theme) { this.theme = theme; }
    public boolean isAiEnabled() { return aiEnabled; }
    public void setAiEnabled(boolean aiEnabled) { this.aiEnabled = aiEnabled; }
    public Instant getExternalAiConsentAt() { return externalAiConsentAt; }
    public void setExternalAiConsentAt(Instant externalAiConsentAt) { this.externalAiConsentAt = externalAiConsentAt; }
    public String getNotificationPrivacy() { return notificationPrivacy; }
    public void setNotificationPrivacy(String notificationPrivacy) { this.notificationPrivacy = notificationPrivacy; }
    public boolean isBriefingEnabled() { return briefingEnabled; }
    public void setBriefingEnabled(boolean briefingEnabled) { this.briefingEnabled = briefingEnabled; }
    public LocalTime getBriefingTime() { return briefingTime; }
    public void setBriefingTime(LocalTime briefingTime) { this.briefingTime = briefingTime; }
    public String getBriefingWeekdays() { return briefingWeekdays; }
    public void setBriefingWeekdays(String briefingWeekdays) { this.briefingWeekdays = briefingWeekdays; }
    public boolean isWeeklyReminderEnabled() { return weeklyReminderEnabled; }
    public void setWeeklyReminderEnabled(boolean weeklyReminderEnabled) { this.weeklyReminderEnabled = weeklyReminderEnabled; }
    public short getWeeklyReminderDay() { return weeklyReminderDay; }
    public void setWeeklyReminderDay(short weeklyReminderDay) { this.weeklyReminderDay = weeklyReminderDay; }
    public LocalTime getWeeklyReminderTime() { return weeklyReminderTime; }
    public void setWeeklyReminderTime(LocalTime weeklyReminderTime) { this.weeklyReminderTime = weeklyReminderTime; }
    public LocalTime getDefaultReminderTime() { return defaultReminderTime; }
    public void setDefaultReminderTime(LocalTime defaultReminderTime) { this.defaultReminderTime = defaultReminderTime; }
    public Integer getArchivedMemberRetentionDays() { return archivedMemberRetentionDays; }
    public void setArchivedMemberRetentionDays(Integer v) { this.archivedMemberRetentionDays = v; }
    public Integer getReportRetentionDays() { return reportRetentionDays; }
    public void setReportRetentionDays(Integer v) { this.reportRetentionDays = v; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
