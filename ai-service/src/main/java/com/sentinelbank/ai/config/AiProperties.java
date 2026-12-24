package com.sentinelbank.ai.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sentinelbank.ai")
public record AiProperties(String apiKey, String baseUrl, String model, String reasoningEffort, int maxTokens,
                           Duration timeout, int questionsPerMinute, String threatServiceUrl) {

    @Override
    public String toString() { // never print the key
        return "AiProperties[model=" + model + ", baseUrl=" + baseUrl + "]";
    }
}
