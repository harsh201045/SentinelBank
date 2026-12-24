package com.sentinelbank.common.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The JSON message on the "threat-alerts" topic. Sent when an incident is opened, and again if it becomes CRITICAL.
 * The message key is the employee. Like every event, it can arrive twice: use alertId to ignore repeats.
 */
public record ThreatAlert(
        UUID alertId,
        long incidentId,
        Instant timestamp,
        String employee,
        String severity,
        int riskScore,
        boolean employeeBlocked,
        List<Reason> reasons) {

    /** One rule that fired, with an explanation a human can read. */
    public record Reason(String rule, int points, String description, Instant occurredAt) {
    }
}
