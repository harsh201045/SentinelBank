package com.sentinelbank.audit.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.messaging.DeadLetters;

/** Topics this service needs, and what happens when an event can't be stored (see DeadLetters). */
@Configuration
public class KafkaConfig {

    public static final String DEAD_LETTER_TOPIC = KafkaTopics.USER_ACTIVITY + "-dlt";

    @Bean
    NewTopic userActivityTopic() {
        return TopicBuilder.name(KafkaTopics.USER_ACTIVITY).partitions(KafkaTopics.PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic accessEventsTopic() {
        return TopicBuilder.name(KafkaTopics.ACCESS_EVENTS).partitions(KafkaTopics.PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic complianceViolationsTopic() {
        return TopicBuilder.name(KafkaTopics.COMPLIANCE_VIOLATIONS).partitions(KafkaTopics.PARTITIONS).replicas(1).build();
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
