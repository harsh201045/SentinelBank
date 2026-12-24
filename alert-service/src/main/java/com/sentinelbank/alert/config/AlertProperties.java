package com.sentinelbank.alert.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sentinelbank.alerts")
public record AlertProperties(Email email, Slack slack, Live live) {

    public record Email(String from, String to) {
    }

    public record Slack(String webhookUrl) {
        @Override
        public String toString() { // never print the secret address
            return "Slack[enabled=" + !webhookUrl.isBlank() + "]";
        }
    }

    public record Live(List<String> allowedOrigins) {
    }
}
