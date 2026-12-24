package com.sentinelbank.alert;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.stereotype.Component;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.ThreatAlert;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.messaging.ActivityEventParser;
import com.sentinelbank.common.messaging.ThreatAlertParser;

/** Turns the messages of both topics into the same kind of alert. */
@Component
public class AlertReader {

    private final ThreatAlertParser threatAlerts;
    private final ActivityEventParser events;

    public AlertReader(ThreatAlertParser threatAlerts, ActivityEventParser events) {
        this.threatAlerts = threatAlerts;
        this.events = events;
    }

    /** Empty: nothing to tell anyone, e.g. a violation that is resolved. */
    public Optional<Alert> read(ConsumerRecord<String, String> message) {
        return message.topic().equals(KafkaTopics.THREAT_ALERTS)
                ? Optional.of(incident(threatAlerts.parse(message.value())))
                : violation(events.parse(message.value()));
    }

    private static Alert incident(ThreatAlert alert) {
        return new Alert(alert.alertId(), alert.severity(), "Incident " + alert.incidentId(),
                "Risk score " + alert.riskScore() + (alert.employeeBlocked() ? ", employee blocked" : ""),
                alert.employee(), alert.reasons().stream().map(ThreatAlert.Reason::description).toList(),
                "/api/threats/incidents/" + alert.incidentId(), alert.timestamp());
    }

    private static Optional<Alert> violation(UserActivityEvent event) {
        if (!event.action().equals("COMPLIANCE_VIOLATION")) {
            return Optional.empty();
        }
        Map<String, Object> details = event.details() != null ? event.details() : Map.of();
        return Optional.of(new Alert(event.eventId(), String.valueOf(details.get("severity")),
                "Compliance violation " + details.get("violationId"), String.valueOf(details.get("rule")),
                event.resourceId(), List.of(String.valueOf(details.get("description"))),
                "/api/compliance/violations", event.timestamp()));
    }
}
