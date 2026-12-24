package com.sentinelbank.access.config;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.messaging.Outbox;
import com.sentinelbank.common.web.CorrelationIdMdcFilter;

/** Reports every step of a role's life to the access-events topic: read by the audit log and threat detection. */
@Component
public class AccessEventPublisher {

    /** The actor when the service acts by itself. Not a possible username, so nobody can pose as it. */
    public static final String SYSTEM = "system:access-governance";

    private static final String SOURCE = "access-governance-service";

    private final Outbox outbox;

    public AccessEventPublisher(Outbox outbox) {
        this.outbox = outbox;
    }

    public void success(String actor, String action, String resourceType, Object resourceId, Map<String, Object> details) {
        publish(actor, action, resourceType, resourceId, "SUCCESS", details);
    }

    /** A refused request, e.g. because of separation of duties. */
    public void refused(String actor, String action, String resourceType, Object resourceId, Map<String, Object> details) {
        publish(actor, action, resourceType, resourceId, "DENIED", details);
    }

    public void denied(String actor, String endpoint, String reason) {
        publish(actor, "ACCESS_DENIED", "endpoint", endpoint, "DENIED", Map.of("reason", reason));
    }

    private void publish(String actor, String action, String resourceType, Object resourceId, String outcome,
                         Map<String, Object> details) {
        outbox.save(KafkaTopics.ACCESS_EVENTS, actor, new UserActivityEvent(UUID.randomUUID(), SOURCE, Instant.now(),
                MDC.get(CorrelationIdMdcFilter.MDC_KEY), MDC.get(CorrelationIdMdcFilter.CLIENT_IP_MDC_KEY), actor,
                action, resourceType, String.valueOf(resourceId), null, outcome, details));
    }
}
