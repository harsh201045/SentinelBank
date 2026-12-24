package com.sentinelbank.threat.detection;

import static com.sentinelbank.threat.detection.Rule.ACCESS_PROBING;
import static com.sentinelbank.threat.detection.Rule.BULK_ACCESS;
import static com.sentinelbank.threat.detection.Rule.MASS_DOWNLOAD;
import static com.sentinelbank.threat.detection.Rule.NEW_IP_ADDRESS;
import static com.sentinelbank.threat.detection.Rule.ODD_HOURS;
import static com.sentinelbank.threat.detection.Rule.PII_REVEAL_SPIKE;
import static com.sentinelbank.threat.detection.Rule.RATE_LIMITED;
import static com.sentinelbank.threat.detection.Rule.SEPARATION_OF_DUTIES;
import static com.sentinelbank.threat.detection.Rule.UNUSUAL_VOLUME;
import static com.sentinelbank.threat.detection.Rule.VIP_SNOOPING;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.threat.config.ThreatProperties;
import com.sentinelbank.threat.detection.ActivityRepository.DailyVolume;

/**
 * Decides which rules a new event triggers. The event itself is already saved, so the counts include it.
 *
 * Time always means the time of the event, not the time we process it: the result
 * is the same if Kafka delivers the event a few minutes late.
 */
@Component
public class RuleEngine {

    private static final Duration SHORT_WINDOW = Duration.ofMinutes(10);
    private static final Duration LONG_WINDOW = Duration.ofHours(1);

    private static final int BULK_RECORDS = 200;
    private static final int MASS_RECORDS = 1000;
    private static final int VIP_CUSTOMERS = 3;
    private static final int DENIALS = 5;
    private static final int PII_REVEALS = 5;

    /** Without some history, "unusual" means nothing: a new employee's first day would always look strange. */
    private static final int BASELINE_DAYS = 5;
    private static final int UNUSUAL_FACTOR = 3;
    /** Three times a very quiet day is still a quiet day. */
    private static final int UNUSUAL_MINIMUM = 50;

    private final ActivityRepository activity;
    private final ThreatProperties properties;

    public RuleEngine(ActivityRepository activity, ThreatProperties properties) {
        this.activity = activity;
        this.properties = properties;
    }

    /** @param resetAt activity up to this moment was already reviewed by a human, and doesn't count again */
    List<RiskSignal> evaluate(UserActivityEvent event, Instant resetAt) {
        List<RiskSignal> fired = new ArrayList<>();
        for (Rule rule : Rule.values()) {
            // The cheap check first: most rules need a query or two
            if (!activity.firedSince(event.actor(), rule, latest(event.timestamp().minus(rule.cooldown()), resetAt))) {
                check(rule, event, resetAt).ifPresent(description ->
                        fired.add(new RiskSignal(rule.name(), rule.points(), description, event.timestamp())));
            }
        }
        return fired;
    }

    /** The explanation if the rule fires, otherwise empty. */
    private Optional<String> check(Rule rule, UserActivityEvent e, Instant resetAt) {
        String actor = e.actor();
        Instant now = e.timestamp();
        Instant shortWindow = latest(now.minus(SHORT_WINDOW), resetAt);
        Instant longWindow = latest(now.minus(LONG_WINDOW), resetAt);

        return switch (rule) {
            case BULK_ACCESS -> atLeast(BULK_RECORDS, activity.recordsViewed(actor, shortWindow, now),
                    "Viewed %d customer records within 10 minutes");
            case MASS_DOWNLOAD -> atLeast(MASS_RECORDS, activity.recordsViewed(actor, shortWindow, now),
                    "Viewed %d customer records within 10 minutes, a mass download");
            case VIP_SNOOPING -> atLeast(VIP_CUSTOMERS, activity.distinctVipCustomers(actor, longWindow, now),
                    "Looked at %d different VIP customers within an hour");
            case ACCESS_PROBING -> atLeast(DENIALS, activity.count(actor, "ACCESS_DENIED", shortWindow, now),
                    "Was refused access %d times within 10 minutes");
            case PII_REVEAL_SPIKE -> atLeast(PII_REVEALS, activity.count(actor, "REVEAL_PII", longWindow, now),
                    "Revealed unmasked personal data %d times within an hour");
            case SEPARATION_OF_DUTIES -> when(e.action().equals("SEPARATION_OF_DUTIES_VIOLATION"),
                    "Tried to approve their own " + (e.resourceType() != null ? e.resourceType() : "request"));
            case RATE_LIMITED -> when(e.action().equals("RATE_LIMITED"),
                    "Sent requests faster than a person can, probably with a script");
            case ODD_HOURS -> oddHours(now);
            case NEW_IP_ADDRESS -> when(e.clientIp() != null
                            && !activity.ipSeenBefore(actor, e.clientIp(), e.eventId())
                            && activity.activeDaysBefore(actor, now, properties.zone()) >= BASELINE_DAYS,
                    "Worked from an IP address never seen for this employee: " + e.clientIp());
            case UNUSUAL_VOLUME -> unusualVolume(actor, now, resetAt);
        };
    }

    private Optional<String> oddHours(Instant now) {
        LocalTime time = now.atZone(properties.zone()).toLocalTime();
        boolean open = !time.isBefore(properties.officeOpens()) && time.isBefore(properties.officeCloses());
        return when(!open, "Was active at %02d:%02d, outside office hours".formatted(time.getHour(), time.getMinute()));
    }

    private Optional<String> unusualVolume(String actor, Instant now, Instant resetAt) {
        ZonedDateTime startOfToday = now.atZone(properties.zone()).toLocalDate().atStartOfDay(properties.zone());
        int today = activity.recordsViewed(actor, latest(startOfToday.toInstant(), resetAt), now);
        if (today < UNUSUAL_MINIMUM) {
            return Optional.empty();
        }
        DailyVolume usual = activity.usualDailyVolume(actor, startOfToday);
        return when(usual.activeDays() >= BASELINE_DAYS && today > UNUSUAL_FACTOR * usual.averageRecords(),
                "Viewed %d customer records today, but usually %d per day".formatted(today,
                        Math.round(usual.averageRecords())));
    }

    private static Optional<String> atLeast(int limit, int actual, String description) {
        return when(actual >= limit, description.formatted(actual));
    }

    private static Optional<String> when(boolean fires, String description) {
        return fires ? Optional.of(description) : Optional.empty();
    }

    private static Instant latest(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }
}
