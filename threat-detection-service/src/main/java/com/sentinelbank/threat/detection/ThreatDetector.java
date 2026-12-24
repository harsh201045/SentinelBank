package com.sentinelbank.threat.detection;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.messaging.ActivityEventParser;
import com.sentinelbank.threat.config.ActivityPublisher;
import com.sentinelbank.threat.detection.RiskScores.RiskScore;
import com.sentinelbank.threat.incident.IncidentService;

import io.micrometer.core.instrument.Metrics;

/** The heart of the service: event in, rules checked, score calculated, incident opened, employee blocked. */
@Component
public class ThreatDetector {

    private static final Logger log = LoggerFactory.getLogger(ThreatDetector.class);

    private static final Set<String> SHOWS_ONE_RECORD =
            Set.of("VIEW_CUSTOMER", "SEARCH_CUSTOMER", "REVEAL_PII", "VIEW_ACCOUNT");
    /** One day more than the 30 days of the baselines. */
    private static final Duration OBSERVATION_LIFETIME = Duration.ofDays(31);

    private final ActivityEventParser parser;
    private final ActivityRepository activity;
    private final RuleEngine rules;
    private final RiskScores scores;
    private final IncidentService incidents;

    public ThreatDetector(ActivityEventParser parser, ActivityRepository activity, RuleEngine rules,
                          RiskScores scores, IncidentService incidents) {
        this.parser = parser;
        this.activity = activity;
        this.rules = rules;
        this.scores = scores;
        this.incidents = incidents;
        // Start every counter at 0: Prometheus can't see the first step of a counter that appears later
        for (Rule rule : Rule.values()) {
            Metrics.counter("sentinelbank.risk.signals", "rule", rule.name());
        }
    }

    /** One transaction: if anything fails, nothing is saved and Kafka delivers the event again. */
    @KafkaListener(topics = {KafkaTopics.USER_ACTIVITY, KafkaTopics.ACCESS_EVENTS})
    @Transactional
    public void onEvent(String message) {
        UserActivityEvent event = parser.parse(message);
        // Our own events (analysts closing incidents), and a blocked employee knocking on the door, are no new risk
        if (event.source().equals(ActivityPublisher.SOURCE) || event.action().equals("BLOCKED_USER_REQUEST")
                || event.actor().equals("anonymous") || event.actor().startsWith("system:")) {
            return;
        }
        activity.lockEmployee(event.actor());
        if (!activity.save(event, recordCount(event), Boolean.TRUE.equals(detail(event, "vip")))) {
            return;
        }
        Instant countedSince = scores.countedSince(event.actor());
        if (!event.timestamp().isAfter(countedSince)) {
            return; // old events (first start, long outage) only feed the baselines
        }

        List<RiskSignal> fired = rules.evaluate(event, countedSince);
        if (fired.isEmpty()) {
            return;
        }
        fired.forEach(signal -> activity.saveSignal(event.eventId(), event.actor(), signal));
        fired.forEach(signal -> Metrics.counter("sentinelbank.risk.signals", "rule", signal.rule().toString()).increment());
        RiskScore risk = scores.of(event.actor());
        fired.forEach(signal -> log.warn("Rule {} fired for {}: {}. Risk score is now {}", signal.rule(),
                risk.employee().replaceAll("[\\r\\n\\t]", "_"), signal.description(), risk.score()));

        incidents.onRiskIncreased(risk)
                .ifPresent(incidentId -> activity.attachSignals(incidentId, event.actor(), countedSince));
    }

    @Scheduled(cron = "0 30 3 * * *")
    void deleteOldObservations() {
        log.info("Deleted {} old activity observations", activity.deleteObservationsOlderThan(OBSERVATION_LIFETIME));
    }

    private static int recordCount(UserActivityEvent event) {
        if (event.action().equals("LIST_CUSTOMERS")) {
            return detail(event, "recordCount") instanceof Number count ? count.intValue() : 0;
        }
        return SHOWS_ONE_RECORD.contains(event.action()) ? 1 : 0;
    }

    private static Object detail(UserActivityEvent event, String name) {
        return event.details() != null ? event.details().get(name) : null;
    }
}
