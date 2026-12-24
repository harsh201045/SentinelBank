package com.sentinelbank.threat.config;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sentinelbank.threats")
public record ThreatProperties(ZoneId zone, LocalTime officeOpens, LocalTime officeCloses, int incidentThreshold,
                               int blockThreshold, Duration scoreHalfLife) {
}
