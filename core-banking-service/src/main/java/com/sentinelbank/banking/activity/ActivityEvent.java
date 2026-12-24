package com.sentinelbank.banking.activity;

import java.time.Instant;
import java.util.Map;

/**
 * One thing an employee did: who, what, on which resource, and whether it was allowed.
 * Sent to Kafka as a UserActivityEvent (see OutboxActivityRecorder).
 */
public record ActivityEvent(
        Instant timestamp,
        String correlationId,
        String clientIp,
        String actor,
        ActivityAction action,
        String resourceType,
        String resourceId,
        String branch,
        Outcome outcome,
        Map<String, Object> details) {

    public enum Outcome {
        SUCCESS,
        DENIED
    }
}
