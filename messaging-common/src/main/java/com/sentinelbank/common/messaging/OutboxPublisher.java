package com.sentinelbank.common.messaging;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Metrics;

/**
 * Moves events from the outbox table to Kafka, oldest first.
 *
 * A row is deleted only after Kafka confirmed it. If the app dies in between, the
 * event is sent again after the restart: "at least once" delivery. The audit
 * service (and every other consumer) recognizes repeats by their ID.
 */
@ConditionalOnProperty(name = "sentinelbank.outbox.publisher.enabled", havingValue = "true")
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private static final int BATCH_SIZE = 100;
    /** Longer than the producer's own delivery.timeout.ms, so Kafka's answer always arrives first. */
    private static final long CONFIRM_TIMEOUT_SECONDS = 15;
    /** Any fixed number works, as long as nothing else in this database uses it as an advisory lock. */
    private static final long PUBLISHER_LOCK = 4_201_001L;

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate transaction;
    private boolean failing;

    public OutboxPublisher(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka,
                           PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.transaction = new TransactionTemplate(transactionManager);
        // Normally close to 0. If it keeps growing, events aren't reaching Kafka
        Gauge.builder("sentinelbank.outbox.waiting", jdbc,
                db -> db.queryForObject("SELECT count(*) FROM outbox", Long.class)).register(Metrics.globalRegistry);
    }

    @Scheduled(fixedDelayString = "${sentinelbank.outbox.publisher.interval}")
    public void publishWaitingEvents() {
        try {
            int sent;
            do {
                sent = transaction.execute(status -> publishBatch());
            } while (sent == BATCH_SIZE);
            if (failing) {
                log.info("Events are reaching Kafka again");
                failing = false;
            }
        } catch (RuntimeException e) {
            if (!failing) { // log an outage once, not twice a second
                log.error("Can't send events to Kafka. They stay in the outbox and will be retried", e);
                failing = true;
            }
        }
    }

    private int publishBatch() {
        // With several instances of this service, only one may publish at a time, or events could get out of order.
        // The lock is released automatically when the transaction ends.
        Boolean locked = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class, PUBLISHER_LOCK);
        if (!Boolean.TRUE.equals(locked)) {
            return 0;
        }
        List<OutboxRow> rows = jdbc.query("SELECT id, topic, event_key, payload FROM outbox ORDER BY id LIMIT ?",
                (rs, i) -> new OutboxRow(rs.getLong("id"), rs.getString("topic"), rs.getString("event_key"), rs.getString("payload")),
                BATCH_SIZE);
        if (rows.isEmpty()) {
            return 0;
        }

        CompletableFuture<?>[] confirmations = rows.stream()
                .map(row -> kafka.send(row.topic(), row.key(), row.payload()))
                .toArray(CompletableFuture[]::new);
        // Throws if any event wasn't confirmed: the transaction rolls back and nothing is deleted
        CompletableFuture.allOf(confirmations).orTimeout(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS).join();

        jdbc.batchUpdate("DELETE FROM outbox WHERE id = ?",
                rows.stream().map(row -> new Object[] {row.id()}).toList());
        return rows.size();
    }

    private record OutboxRow(long id, String topic, String key, String payload) {
    }
}
