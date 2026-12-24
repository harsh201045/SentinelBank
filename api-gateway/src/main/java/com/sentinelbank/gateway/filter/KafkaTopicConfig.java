package com.sentinelbank.gateway.filter;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

import com.sentinelbank.common.event.KafkaTopics;

/** Creates the topic if it doesn't exist yet (the broker never creates topics by itself). */
@Configuration
@ConditionalOnProperty(name = "sentinelbank.events.enabled", havingValue = "true")
public class KafkaTopicConfig {

    @Bean
    NewTopic userActivityTopic() {
        return TopicBuilder.name(KafkaTopics.USER_ACTIVITY).partitions(KafkaTopics.PARTITIONS).replicas(1).build();
    }
}
