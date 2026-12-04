package com.manageros.core.user;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalTime;

public final class PreferencesDtos {

    private PreferencesDtos() {
    }

    public record PreferencesResponse(
            String language, String timeZone, String theme, boolean aiEnabled, Instant externalAiConsentAt,
            String notificationPrivacy, boolean briefingEnabled, LocalTime briefingTime, String briefingWeekdays,
            boolean weeklyReminderEnabled, int weeklyReminderDay, LocalTime weeklyReminderTime,
            LocalTime defaultReminderTime, Integer archivedMemberRetentionDays, Integer reportRetentionDays,
            long version) {

        public static PreferencesResponse from(UserPreferences p) {
            return new PreferencesResponse(p.getLanguage(), p.getTimeZone(), p.getTheme(), p.isAiEnabled(),
                    p.getExternalAiConsentAt(), p.getNotificationPrivacy(), p.isBriefingEnabled(), p.getBriefingTime(),
                    p.getBriefingWeekdays(), p.isWeeklyReminderEnabled(), p.getWeeklyReminderDay(),
                    p.getWeeklyReminderTime(), p.getDefaultReminderTime(), p.getArchivedMemberRetentionDays(),
                    p.getReportRetentionDays(), p.getVersion() == null ? 0 : p.getVersion());
        }
    }

    public record UpdatePreferencesRequest(
            @NotBlank @Pattern(regexp = "tr|en") String language,
            @NotBlank @Size(max = 64) String timeZone,
            @NotBlank @Pattern(regexp = "SYSTEM|LIGHT|DARK") String theme,
            boolean aiEnabled,
            @NotBlank @Pattern(regexp = "GENERIC|DETAILED") String notificationPrivacy,
            boolean briefingEnabled,
            @NotNull LocalTime briefingTime,
            @NotBlank @Pattern(regexp = "^[1-7](,[1-7]){0,6}$") String briefingWeekdays,
            boolean weeklyReminderEnabled,
            @Min(1) @Max(7) int weeklyReminderDay,
            @NotNull LocalTime weeklyReminderTime,
            @NotNull LocalTime defaultReminderTime,
            @Min(30) @Max(3650) Integer archivedMemberRetentionDays,
            @Min(30) @Max(3650) Integer reportRetentionDays,
            Long version) {
    }

    public record ExternalAiConsentRequest(boolean granted) {
    }
}
