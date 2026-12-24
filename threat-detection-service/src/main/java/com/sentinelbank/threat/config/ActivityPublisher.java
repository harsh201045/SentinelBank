package com.sentinelbank.threat.config;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.messaging.Outbox;
import com.sentinelbank.common.web.CorrelationIdMdcFilter;

/** Reports what this service and its users do, so that it ends up in the audit log like everything else. */
@Component
public class ActivityPublisher {

    public static final String SOURCE = "threat-detection-service";
    /** The actor when the service acts by itself. Not a possible username, so nobody can pose as it. */
    public static final String SYSTEM = "system:threat-detection";

    private final Outbox outbox;

    public ActivityPublisher(Outbox outbox) {
        this.outbox = outbox;
    }

    public void success(String actor, String action, String resourceType, String resourceId, Map<String, Object> details) {
        publish(actor, action, resourceType, resourceId, "SUCCESS", details);
    }

    public void denied(String actor, String endpoint, String reason) {
        publish(actor, "ACCESS_DENIED", "endpoint", endpoint, "DENIED", Map.of("reason", reason));
    }

    private void publish(String actor, String action, String resourceType, String resourceId, String outcome,
                         Map<String, Object> details) {
        outbox.save(KafkaTopics.USER_ACTIVITY, actor, new UserActivityEvent(UUID.randomUUID(), SOURCE, Instant.now(),
                MDC.get(CorrelationIdMdcFilter.MDC_KEY), MDC.get(CorrelationIdMdcFilter.CLIENT_IP_MDC_KEY), actor,
                action, resourceType, resourceId, null, outcome, details));
    }
}
