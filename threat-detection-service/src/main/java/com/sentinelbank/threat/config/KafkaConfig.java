package com.sentinelbank.threat.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.messaging.DeadLetters;

/** Topics this service needs, and what happens when an event can't be processed (see DeadLetters). */
@Configuration
public class KafkaConfig {

    /** Separate from the audit service's: each consumer has its own problems. */
    static final String DEAD_LETTER_TOPIC = KafkaTopics.USER_ACTIVITY + "-threat-dlt";

    @Bean
    NewTopic userActivityTopic() {
        return TopicBuilder.name(KafkaTopics.USER_ACTIVITY).partitions(KafkaTopics.PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic threatAlertsTopic() {
        return TopicBuilder.name(KafkaTopics.THREAT_ALERTS).partitions(KafkaTopics.PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic accessEventsTopic() {
        return TopicBuilder.name(KafkaTopics.ACCESS_EVENTS).partitions(KafkaTopics.PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic deadLetterTopic() {
        return TopicBuilder.name(DEAD_LETTER_TOPIC).partitions(1).replicas(1).build();
    }

    @Bean
    CommonErrorHandler kafkaErrorHandler(KafkaTemplate<Object, Object> kafka) {
        return DeadLetters.errorHandler(kafka, DEAD_LETTER_TOPIC);
    }
}
