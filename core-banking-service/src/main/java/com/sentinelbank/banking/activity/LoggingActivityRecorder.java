package com.sentinelbank.banking.activity;

import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes every activity event as one structured log line, logger name "ACTIVITY".
 * For developers reading the console. The official record is the event in Kafka (OutboxActivityRecorder).
 */
@Component
public class LoggingActivityRecorder {

    private static final Logger log = LoggerFactory.getLogger("ACTIVITY");

    public void record(ActivityEvent e) {
        String line = "action={} outcome={} actor={} resource={}:{} branch={} details={}";
        Object[] args = {e.action(), e.outcome(), safe(e.actor()), e.resourceType(), safe(e.resourceId()),
                e.branch(), format(e.details())};
        if (e.action().isSensitive() || e.outcome() == ActivityEvent.Outcome.DENIED) {
            log.warn(line, args);
        } else {
            log.info(line, args);
        }
    }

    private static String format(Map<String, Object> details) {
        if (details == null || details.isEmpty()) {
            return "{}";
        }
        return details.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + safe(String.valueOf(entry.getValue())))
                .collect(Collectors.joining(", ", "{", "}"));
    }

    /** Some values come from users (e.g. a PII access reason). Strip line breaks so nobody can forge log lines. */
    private static String safe(String value) {
        return value == null ? null : value.replaceAll("[\\r\\n\\t]", "_");
    }
}
