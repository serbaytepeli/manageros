package com.manageros.core.user;

import com.manageros.core.auth.UserRegisteredEvent;
import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.time.TimeService;
import com.manageros.core.user.PreferencesDtos.PreferencesResponse;
import com.manageros.core.user.PreferencesDtos.UpdatePreferencesRequest;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PreferencesService {

    private final UserPreferencesRepository repository;
    private final TimeService time;
    private final AuditService audit;

    public PreferencesService(UserPreferencesRepository repository, TimeService time, AuditService audit) {
        this.repository = repository;
        this.time = time;
        this.audit = audit;
    }

    @EventListener
    public void onUserRegistered(UserRegisteredEvent event) {
        repository.save(new UserPreferences(event.userId(), event.language(), event.timeZone()));
    }

    @Transactional(readOnly = true)
    public UserPreferences getEntity(UUID userId) {
        return repository.findById(userId).orElseThrow(() -> NotFoundException.of("preferences"));
    }

    @Transactional(readOnly = true)
    public PreferencesResponse get(UUID userId) {
        return PreferencesResponse.from(getEntity(userId));
    }

    @Transactional(readOnly = true)
    public ZoneId zone(UUID userId) {
        return repository.findById(userId).map(p -> TimeService.zoneOrDefault(p.getTimeZone())).orElse(TimeService.DEFAULT_ZONE);
    }

    @Transactional
    public PreferencesResponse update(UUID userId, UpdatePreferencesRequest r) {
        UserPreferences p = getEntity(userId);
        ConflictException.checkVersion(r.version(), p.getVersion());
        try {
            ZoneId.of(r.timeZone());
        } catch (Exception e) {
            throw new BadRequestException("invalid-time-zone", "Unknown time zone");
        }
        p.setLanguage(r.language());
        p.setTimeZone(r.timeZone());
        p.setTheme(r.theme());
        p.setAiEnabled(r.aiEnabled());
        p.setNotificationPrivacy(r.notificationPrivacy());
        p.setBriefingEnabled(r.briefingEnabled());
        p.setBriefingTime(r.briefingTime());
        p.setBriefingWeekdays(r.briefingWeekdays());
        p.setWeeklyReminderEnabled(r.weeklyReminderEnabled());
        p.setWeeklyReminderDay((short) r.weeklyReminderDay());
        p.setWeeklyReminderTime(r.weeklyReminderTime());
        p.setDefaultReminderTime(r.defaultReminderTime());
        p.setArchivedMemberRetentionDays(r.archivedMemberRetentionDays());
        p.setReportRetentionDays(r.reportRetentionDays());
        repository.flush();
        return PreferencesResponse.from(p);
    }

    @Transactional
    public PreferencesResponse setExternalAiConsent(UUID userId, boolean granted) {
        UserPreferences p = getEntity(userId);
        p.setExternalAiConsentAt(granted ? time.now() : null);
        audit.record(userId, granted ? "EXTERNAL_AI_CONSENT_GRANTED" : "EXTERNAL_AI_CONSENT_WITHDRAWN", "USER", userId);
        repository.flush();
        return PreferencesResponse.from(p);
    }
}
