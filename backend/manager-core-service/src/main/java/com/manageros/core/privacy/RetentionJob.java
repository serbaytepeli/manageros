package com.manageros.core.privacy;

import com.manageros.core.auth.AuthSessionRepository;
import com.manageros.core.capture.CaptureDraftRepository;
import com.manageros.core.common.idempotency.IdempotencyRepository;
import com.manageros.core.common.time.TimeService;
import com.manageros.core.user.UserPreferences;
import com.manageros.core.user.UserPreferencesRepository;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Daily housekeeping: retention policies, expired drafts, idempotency keys and stale sessions. */
@Component
@ConditionalOnProperty(name = "manageros.retention.enabled", havingValue = "true", matchIfMissing = true)
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    private final UserPreferencesRepository preferences;
    private final PrivacyService privacy;
    private final CaptureDraftRepository drafts;
    private final IdempotencyRepository idempotency;
    private final AuthSessionRepository sessions;
    private final TimeService time;
    private final TransactionTemplate tx;

    public RetentionJob(UserPreferencesRepository preferences, PrivacyService privacy, CaptureDraftRepository drafts,
                        IdempotencyRepository idempotency, AuthSessionRepository sessions, TimeService time,
                        TransactionTemplate tx) {
        this.preferences = preferences;
        this.privacy = privacy;
        this.drafts = drafts;
        this.idempotency = idempotency;
        this.sessions = sessions;
        this.time = time;
        this.tx = tx;
    }

    @Scheduled(cron = "${manageros.retention.cron:0 15 3 * * *}", zone = "UTC")
    public void run() {
        int members = 0;
        int reports = 0;
        for (UserPreferences p : preferences.findAllByArchivedMemberRetentionDaysIsNotNullOrReportRetentionDaysIsNotNull()) {
            try {
                if (p.getArchivedMemberRetentionDays() != null) {
                    members += privacy.applyMemberRetention(p.getUserId(), p.getArchivedMemberRetentionDays());
                }
                if (p.getReportRetentionDays() != null) {
                    reports += privacy.applyReportRetention(p.getUserId(), p.getReportRetentionDays());
                }
            } catch (RuntimeException e) {
                log.error("Retention failed for one account ({})", e.getClass().getSimpleName());
            }
        }
        Integer purged = tx.execute(s -> drafts.purge(time.now(), time.now().minus(Duration.ofDays(1)))
                + idempotency.purgeOlderThan(time.now().minus(Duration.ofDays(7)))
                + sessions.purgeInactive(time.now().minus(Duration.ofDays(30))));
        log.info("Retention run complete: members={}, reports={}, housekeepingRows={}", members, reports, purged);
    }
}
