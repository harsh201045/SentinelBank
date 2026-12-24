package com.sentinelbank.banking.activity;

import java.time.Instant;
import java.util.Map;

import org.slf4j.MDC;

import com.sentinelbank.banking.activity.ActivityEvent.Outcome;
import com.sentinelbank.banking.security.CurrentEmployee;

/**
 * Records employee activity.
 *
 * The implementation (OutboxActivityRecorder) sends it to Kafka through an outbox table.
 * The banking code only knows this interface.
 */
public interface ActivityRecorder {

    void record(ActivityEvent event);

    default void success(CurrentEmployee actor, ActivityAction action, String resourceType, String resourceId,
                         String branch, Map<String, Object> details) {
        record(new ActivityEvent(Instant.now(), MDC.get("correlationId"), MDC.get("clientIp"), actor.username(), action,
                resourceType, resourceId, branch, Outcome.SUCCESS, details));
    }

    default void denied(String actor, ActivityAction action, String resourceType, String resourceId,
                        String branch, Map<String, Object> details) {
        record(new ActivityEvent(Instant.now(), MDC.get("correlationId"), MDC.get("clientIp"), actor, action,
                resourceType, resourceId, branch, Outcome.DENIED, details));
    }
}
