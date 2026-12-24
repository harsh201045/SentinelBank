package com.sentinelbank.audit.chain;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sentinelbank.audit")
public record AuditProperties(String chainKey) {
}
