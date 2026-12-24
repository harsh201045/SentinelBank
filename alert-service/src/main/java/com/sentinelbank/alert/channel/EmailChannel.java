package com.sentinelbank.alert.channel;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import com.sentinelbank.alert.Alert;
import com.sentinelbank.alert.AlertReader;
import com.sentinelbank.alert.config.AlertProperties;
import com.sentinelbank.common.event.KafkaTopics;

/** Emails the security team. Plain text, so nothing in an event can turn into a link or a script. */
@Component
public class EmailChannel extends AlertChannel {

    private final JavaMailSender mail;
    private final AlertProperties.Email settings;

    public EmailChannel(AlertReader reader, JavaMailSender mail, AlertProperties properties) {
        super("email", reader);
        this.mail = mail;
        this.settings = properties.email();
    }

    @KafkaListener(topics = {KafkaTopics.THREAT_ALERTS, KafkaTopics.COMPLIANCE_VIOLATIONS}, groupId = "alert-service-email")
    void onMessage(ConsumerRecord<String, String> message) {
        handle(message);
    }

    @Override
    protected void send(Alert alert) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(settings.from());
        message.setTo(settings.to());
        // No name in the subject: it shows up on locked phones
        message.setSubject("[" + alert.severity() + "] " + alert.reference());
        message.setText("""
                %s
                %s

                Employee: %s
                Time: %s

                %s

                Details: %s
                """.formatted(alert.reference(), alert.title(), alert.employee(), alert.time(),
                String.join("\n", alert.details().stream().map(detail -> "- " + detail).toList()), alert.link()));
        mail.send(message);
    }
}
