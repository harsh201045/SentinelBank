package com.sentinelbank.banking.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

import com.sentinelbank.common.event.KafkaTopics;

/** Creates the topic if it doesn't exist yet (the broker never creates topics by itself). */
@Configuration
public class KafkaConfig {

    @Bean
    NewTopic userActivityTopic() {
        // One replica because local Kafka is a single broker. In production: 3.
        return TopicBuilder.name(KafkaTopics.USER_ACTIVITY).partitions(KafkaTopics.PARTITIONS).replicas(1).build();
    }
}
