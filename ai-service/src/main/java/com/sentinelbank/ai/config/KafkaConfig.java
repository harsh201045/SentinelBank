package com.sentinelbank.ai.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin.NewTopics;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.messaging.ActivitySender;
import com.sentinelbank.common.messaging.DeadLetters;

import tools.jackson.databind.json.JsonMapper;

/** Topics this service needs, and what happens when an event can't be processed (see DeadLetters). */
@Configuration
public class KafkaConfig {

    public static final String DEAD_LETTER_TOPIC = "ai-service-dlt";

    @Bean
    NewTopics topics() {
        return new NewTopics(topic(KafkaTopics.USER_ACTIVITY, KafkaTopics.PARTITIONS),
                topic(KafkaTopics.ACCESS_EVENTS, KafkaTopics.PARTITIONS),
                topic(KafkaTopics.COMPLIANCE_VIOLATIONS, KafkaTopics.PARTITIONS),
                topic(KafkaTopics.THREAT_ALERTS, KafkaTopics.PARTITIONS),
                topic(DEAD_LETTER_TOPIC, 1));
    }

    private static NewTopic topic(String name, int partitions) {
        return TopicBuilder.name(name).partitions(partitions).replicas(1).build();
    }

    @Bean
    ActivitySender activitySender(KafkaTemplate<Object, Object> kafka, JsonMapper json) {
        return new ActivitySender(kafka, json, "ai-service");
    }

    @Bean
    CommonErrorHandler kafkaErrorHandler(KafkaTemplate<Object, Object> kafka) {
        return DeadLetters.errorHandler(kafka, DEAD_LETTER_TOPIC);
    }
}
