package com.sentinelbank.common.messaging;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.core.KafkaTemplate;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.web.CorrelationIdMdcFilter;
import com.sentinelbank.common.web.NotRecordedException;

import tools.jackson.databind.json.JsonMapper;

/**
 * Reports what people do, for services without a database and therefore without an outbox.
 * It waits until Kafka has the event. If it can't be recorded, the action must not happen.
 */
public class ActivitySender {

    private static final Logger log = LoggerFactory.getLogger(ActivitySender.class);

    private final KafkaTemplate<Object, Object> kafka;
    private final JsonMapper json;
    private final String source;

    public ActivitySender(KafkaTemplate<Object, Object> kafka, JsonMapper json, String source) {
        this.kafka = kafka;
        this.json = json;
        this.source = source;
    }

    public void success(String actor, String action, String resourceType, String resourceId, Map<String, Object> details) {
        send(actor, action, resourceType, resourceId, "SUCCESS", details);
    }

    /** The request is refused either way, so here a Kafka problem is only logged. */
    public void denied(String actor, String endpoint) {
        try {
            send(actor, "ACCESS_DENIED", "endpoint", endpoint, "DENIED", Map.of("reason", "MISSING_ROLE"));
        } catch (NotRecordedException e) {
            log.error("Denied request of {} to {} couldn't be recorded", actor, endpoint, e);
        }
    }

    private void send(String actor, String action, String resourceType, String resourceId, String outcome,
                      Map<String, Object> details) {
        String message = json.writeValueAsString(new UserActivityEvent(UUID.randomUUID(), source, Instant.now(),
                MDC.get(CorrelationIdMdcFilter.MDC_KEY), MDC.get(CorrelationIdMdcFilter.CLIENT_IP_MDC_KEY), actor,
                action, resourceType, resourceId, null, outcome, details));
        try {
            kafka.send(KafkaTopics.USER_ACTIVITY, actor, message).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NotRecordedException(e);
        } catch (Exception e) {
            throw new NotRecordedException(e);
        }
    }
}
