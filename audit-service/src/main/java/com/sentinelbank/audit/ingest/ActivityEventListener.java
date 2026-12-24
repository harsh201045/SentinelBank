package com.sentinelbank.audit.ingest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.sentinelbank.audit.chain.AuditTrail;
import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.messaging.ActivityEventParser;

import io.micrometer.core.instrument.Metrics;

/** Reads activity events from Kafka and adds them to the audit chain. See KafkaConfig for what happens on errors. */
@Component
public class ActivityEventListener {

    private static final Logger log = LoggerFactory.getLogger(ActivityEventListener.class);

    private final AuditTrail auditTrail;
    private final ActivityEventParser parser;

    public ActivityEventListener(AuditTrail auditTrail, ActivityEventParser parser) {
        this.auditTrail = auditTrail;
        this.parser = parser;
    }

    @KafkaListener(topics = {KafkaTopics.USER_ACTIVITY, KafkaTopics.ACCESS_EVENTS, KafkaTopics.COMPLIANCE_VIOLATIONS})
    public void onEvent(String message) {
        UserActivityEvent event = parser.parse(message);
        if (!auditTrail.append(event)) {
            log.info("Event {} is already in the audit log, skipped", event.eventId());
            return;
        }
        Metrics.counter("sentinelbank.audit.entries", "outcome", event.outcome()).increment();
    }
}
