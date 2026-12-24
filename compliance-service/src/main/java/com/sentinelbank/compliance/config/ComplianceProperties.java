package com.sentinelbank.compliance.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sentinelbank.compliance")
public record ComplianceProperties(String checkCron, int inactiveAfterDays, int maxRoles) {
}
