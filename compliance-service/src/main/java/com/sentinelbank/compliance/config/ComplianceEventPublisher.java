package com.sentinelbank.compliance.config;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.messaging.Outbox;
import com.sentinelbank.common.web.CorrelationIdMdcFilter;

/**
 * What the checks find goes to compliance-violations (read by the alert service and the audit log).
 * What people do with this service goes to user-activity, like everywhere else.
 */
@Component
public class ComplianceEventPublisher {

    /** The actor when the service acts by itself. Not a possible username, so nobody can pose as it. */
    public static final String SYSTEM = "system:compliance";

    private static final String SOURCE = "compliance-service";

    private final Outbox outbox;

    public ComplianceEventPublisher(Outbox outbox) {
        this.outbox = outbox;
    }

    public void finding(String action, String employee, Map<String, Object> details) {
        publish(KafkaTopics.COMPLIANCE_VIOLATIONS, SYSTEM, action, "employee", employee, "SUCCESS", details);
    }

    public void checkRun(String startedBy, long runId, Map<String, Object> details) {
        publish(KafkaTopics.COMPLIANCE_VIOLATIONS, startedBy, "COMPLIANCE_CHECK_RUN", "compliance check",
                Long.toString(runId), "SUCCESS", details);
    }

    public void reportDownloaded(String username, String period, Map<String, Object> details) {
        publish(KafkaTopics.USER_ACTIVITY, username, "COMPLIANCE_REPORT_DOWNLOADED", "compliance report", period,
                "SUCCESS", details);
    }

    public void denied(String username, String endpoint) {
        publish(KafkaTopics.USER_ACTIVITY, username, "ACCESS_DENIED", "endpoint", endpoint, "DENIED",
                Map.of("reason", "MISSING_ROLE"));
    }

    private void publish(String topic, String actor, String action, String resourceType, String resourceId,
                         String outcome, Map<String, Object> details) {
        outbox.save(topic, actor, new UserActivityEvent(UUID.randomUUID(), SOURCE, Instant.now(),
                MDC.get(CorrelationIdMdcFilter.MDC_KEY), MDC.get(CorrelationIdMdcFilter.CLIENT_IP_MDC_KEY), actor,
                action, resourceType, resourceId, null, outcome, details));
    }
}
