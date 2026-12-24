package com.sentinelbank.compliance.history;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.messaging.ActivityEventParser;
import com.sentinelbank.common.messaging.InvalidEventException;
import com.sentinelbank.compliance.history.EmployeeHistory.RoleChange;

@Component
public class HistoryListener {

    private final ActivityEventParser parser;
    private final EmployeeHistory history;

    public HistoryListener(ActivityEventParser parser, EmployeeHistory history) {
        this.parser = parser;
        this.history = history;
    }

    @KafkaListener(topics = {KafkaTopics.USER_ACTIVITY, KafkaTopics.ACCESS_EVENTS})
    @Transactional
    public void onEvent(String message) {
        UserActivityEvent event = parser.parse(message);
        if (!event.actor().startsWith("system:")) {
            history.active(event.actor(), event.timestamp());
        }
        // Only believed from the one service that may change roles
        if (event.source().equals("access-governance-service")) {
            switch (event.action()) {
                case "ROLE_GRANTED" -> history.roleChanged(roleChange(event, "GRANTED"));
                case "ROLE_REVOKED" -> history.roleChanged(roleChange(event, "REVOKED"));
                default -> { }
            }
        }
    }

    private static RoleChange roleChange(UserActivityEvent event, String type) {
        if (event.resourceId() == null || event.details() == null
                || !(event.details().get("role") instanceof String role)
                || !(event.details().get("decidedBy") instanceof String decidedBy)) {
            throw new InvalidEventException("Role change without employee, role or decidedBy");
        }
        return new RoleChange(event.eventId(), event.resourceId(), role, type, decidedBy, event.timestamp());
    }
}
