package com.sentinelbank.alert.channel;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.sentinelbank.alert.Alert;
import com.sentinelbank.alert.AlertReader;
import com.sentinelbank.alert.config.AlertProperties;
import com.sentinelbank.common.event.KafkaTopics;

/**
 * Posts to a Slack channel. Slack is outside the bank, so a message only says that something
 * happened and how bad it is, never who it is about.
 */
@Component
public class SlackChannel extends AlertChannel {

    private final String webhookUrl;
    private final RestClient http;

    public SlackChannel(AlertReader reader, AlertProperties properties) {
        super("slack", reader);
        this.webhookUrl = properties.slack().webhookUrl();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requests.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(requests).build();
    }

    public boolean isEnabled() {
        return !webhookUrl.isBlank();
    }

    @KafkaListener(topics = {KafkaTopics.THREAT_ALERTS, KafkaTopics.COMPLIANCE_VIOLATIONS}, groupId = "alert-service-slack",
            autoStartup = "#{__listener.enabled}")
    void onMessage(ConsumerRecord<String, String> message) {
        handle(message);
    }

    @Override
    protected void send(Alert alert) {
        try {
            http.post().uri(webhookUrl).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", "[" + alert.severity() + "] " + alert.reference() + ": open SentinelBank for details"))
                    .retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("Slack returned HTTP " + e.getStatusCode().value());
        } catch (RestClientException e) {
            // Not the cause: its message contains the secret webhook address
            throw new IllegalStateException("Slack can't be reached");
        }
    }
}
