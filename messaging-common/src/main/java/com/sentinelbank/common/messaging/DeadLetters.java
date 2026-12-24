package com.sentinelbank.common.messaging;

import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * What a consumer does when processing an event fails. A security event must never be skipped silently:
 *  - Temporary problem (database down): retry forever, waiting longer each time. Kafka keeps the events.
 *  - Unusable message (broken JSON): move it to a dead-letter topic for a human to look at,
 *    so that one bad message can't block all the good ones behind it.
 */
public final class DeadLetters {

    private static final Logger log = LoggerFactory.getLogger(DeadLetters.class);

    private DeadLetters() {
    }

    public static CommonErrorHandler errorHandler(KafkaTemplate<Object, Object> kafka, String deadLetterTopic) {
        DeadLetterPublishingRecoverer deadLetters = new DeadLetterPublishingRecoverer(kafka,
                (message, e) -> new TopicPartition(deadLetterTopic, 0));

        ExponentialBackOff backOff = new ExponentialBackOff(1000, 2); // 1s, 2s, 4s...
        backOff.setMaxInterval(30_000);                               // ...then every 30s, without end

        DefaultErrorHandler handler = new DefaultErrorHandler((message, e) -> {
            log.error("Unusable event moved to {}: topic={} partition={} offset={}", deadLetterTopic,
                    message.topic(), message.partition(), message.offset());
            deadLetters.accept(message, e);
        }, backOff);
        handler.addNotRetryableExceptions(InvalidEventException.class, DataIntegrityViolationException.class);
        return handler;
    }
}
