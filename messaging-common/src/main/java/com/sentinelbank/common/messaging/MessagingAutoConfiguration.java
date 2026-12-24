package com.sentinelbank.common.messaging;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Registers the shared beans. Only services with sentinelbank.outbox.publisher.enabled=true publish. */
@AutoConfiguration(afterName = "org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration")
@Import({ActivityEventParser.class, ThreatAlertParser.class, MessagingAutoConfiguration.WithDatabase.class, MessagingAutoConfiguration.Publishing.class})
public class MessagingAutoConfiguration {

    /** The outbox is a table, so a service without a database (ai-service) doesn't get one. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnBean(type = "org.springframework.jdbc.core.JdbcTemplate")
    @Import(Outbox.class)
    static class WithDatabase {
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "sentinelbank.outbox.publisher.enabled", havingValue = "true")
    @EnableScheduling
    @Import(OutboxPublisher.class)
    static class Publishing {
    }
}
