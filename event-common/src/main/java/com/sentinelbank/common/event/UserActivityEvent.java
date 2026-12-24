package com.sentinelbank.common.event;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The JSON message on the "user-activity" topic: who did what, on which resource, from where, and was it allowed.
 *
 * The Kafka message key is the actor, so all events of one employee stay in order.
 * An event may be delivered more than once: consumers use eventId to ignore repeats.
 *
 * action and outcome are plain text, not enums: a consumer must still be able to
 * read events with an action that was added after it was built.
 */
public record UserActivityEvent(
        UUID eventId,
        String source,
        Instant timestamp,
        String correlationId,
        String clientIp,
        String actor,
        String action,
        String resourceType,
        String resourceId,
        String branch,
        String outcome,
        Map<String, Object> details) {
}
