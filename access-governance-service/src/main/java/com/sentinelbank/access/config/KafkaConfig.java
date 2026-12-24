package com.sentinelbank.access.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

import com.sentinelbank.common.event.KafkaTopics;

/** Creates the topic if it doesn't exist yet (the broker never creates topics by itself). */
@Configuration
public class KafkaConfig {

    @Bean
    NewTopic accessEventsTopic() {
        return TopicBuilder.name(KafkaTopics.ACCESS_EVENTS).partitions(KafkaTopics.PARTITIONS).replicas(1).build();
    }
}
