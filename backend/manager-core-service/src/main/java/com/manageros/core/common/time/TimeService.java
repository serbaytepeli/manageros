package com.manageros.core.common.time;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.springframework.stereotype.Service;

@Service
public class TimeService {

    public static final ZoneId DEFAULT_ZONE = ZoneId.of("Europe/Istanbul");

    private final Clock clock;

    public TimeService(Clock clock) {
        this.clock = clock;
    }

    public Instant now() {
        return clock.instant();
    }

    public LocalDate today(ZoneId zone) {
        return LocalDate.now(clock.withZone(zone));
    }

    public ZonedDateTime nowIn(ZoneId zone) {
        return ZonedDateTime.now(clock.withZone(zone));
    }

    public static ZoneId zoneOrDefault(String zone) {
        try {
            return zone == null ? DEFAULT_ZONE : ZoneId.of(zone);
        } catch (Exception e) {
            return DEFAULT_ZONE;
        }
    }
}
