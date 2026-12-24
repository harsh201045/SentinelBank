package com.sentinelbank.alert.channel;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;

import com.sentinelbank.alert.Alert;
import com.sentinelbank.alert.AlertReader;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Metrics;

/**
 * One way to reach people. Every channel reads Kafka with its own consumer group, so each one keeps
 * its own place: if the mail server is down, emails wait there and are sent later, while Slack and the
 * live view go on, and nothing is sent twice because another channel failed.
 */
public abstract class AlertChannel {

    private static final int REMEMBERED = 1000;

    private final AlertReader reader;
    private final Counter sent;
    private final Counter failed;
    /** Kafka may deliver a message twice. After a restart this is empty, so a rare repeat is possible. */
    private final Set<UUID> done = Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
            return size() > REMEMBERED;
        }
    });

    protected AlertChannel(String name, AlertReader reader) {
        this.reader = reader;
        this.sent = Metrics.counter("sentinelbank.alerts", "channel", name, "result", "sent");
        this.failed = Metrics.counter("sentinelbank.alerts", "channel", name, "result", "failed");
    }

    /** Throws if it didn't work. Then Kafka's error handler tries again until it does (see DeadLetters). */
    protected abstract void send(Alert alert);

    protected final synchronized void handle(ConsumerRecord<String, String> message) {
        Alert alert = reader.read(message).orElse(null);
        if (alert == null || done.contains(alert.id())) {
            return;
        }
        try {
            send(alert);
        } catch (RuntimeException e) {
            failed.increment();
            throw e;
        }
        done.add(alert.id());
        sent.increment();
    }
}
