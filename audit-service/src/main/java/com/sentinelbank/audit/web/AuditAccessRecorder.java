package com.sentinelbank.audit.web;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import com.sentinelbank.audit.chain.AuditTrail;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.web.CurrentUser;
import com.sentinelbank.common.web.CorrelationIdMdcFilter;

/**
 * "Who watches the watchers?" Reading the audit log is itself an audited action.
 * Written straight into the chain: no need to send our own events through Kafka.
 */
@Component
public class AuditAccessRecorder {

    private static final String SOURCE = "audit-service";

    private final AuditTrail auditTrail;

    public AuditAccessRecorder(AuditTrail auditTrail) {
        this.auditTrail = auditTrail;
    }

    public void success(String action, String resourceType, String resourceId, Map<String, Object> details) {
        record(CurrentUser.usernameOrAnonymous(), action, resourceType, resourceId, "SUCCESS", details);
    }

    public void denied(String user, String endpoint) {
        record(user, "ACCESS_DENIED", "endpoint", endpoint, "DENIED", Map.of("reason", "MISSING_ROLE"));
    }

    private void record(String user, String action, String resourceType, String resourceId, String outcome,
                        Map<String, Object> details) {
        auditTrail.append(new UserActivityEvent(UUID.randomUUID(), SOURCE, Instant.now(),
                MDC.get(CorrelationIdMdcFilter.MDC_KEY), MDC.get(CorrelationIdMdcFilter.CLIENT_IP_MDC_KEY),
                user, action, resourceType, resourceId, null, outcome, details));
    }
}
