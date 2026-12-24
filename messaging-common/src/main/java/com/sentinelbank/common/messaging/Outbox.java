package com.sentinelbank.common.messaging;

import org.springframework.jdbc.core.JdbcTemplate;

import tools.jackson.databind.json.JsonMapper;

/**
 * Saves an event in the service's own "outbox" table. OutboxPublisher then sends it to Kafka.
 *
 * Call it inside the transaction that changes the data the event is about: then
 * either both are saved or neither is. A database and Kafka can't share a
 * transaction, so sending to Kafka directly could lose events or invent them.
 *
 * Each service creates the table itself (id, topic, event_key, payload, created_at).
 */
public class Outbox {

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public Outbox(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Events with the same key are delivered in order. */
    public void save(String topic, String key, Object event) {
        jdbc.update("INSERT INTO outbox (topic, event_key, payload) VALUES (?, ?, ?)",
                topic, key, json.writeValueAsString(event));
    }
}
