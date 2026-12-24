package com.sentinelbank.alert.channel;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.SubProtocolCapable;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import com.sentinelbank.alert.Alert;
import com.sentinelbank.alert.AlertReader;
import com.sentinelbank.common.event.KafkaTopics;

import jakarta.annotation.PreDestroy;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shows alerts the moment they happen, over WebSocket. A new viewer first gets the latest ones.
 *
 * Every running copy of this service needs all alerts for its own viewers, so each uses its own consumer group.
 */
@Component
public class LiveChannel extends AlertChannel implements WebSocketHandler, SubProtocolCapable {

    public static final String SUB_PROTOCOL = "sentinelbank.alerts.v1";

    private static final Logger log = LoggerFactory.getLogger(LiveChannel.class);
    private static final int RECENT = 50;
    private static final int SEND_TIME_LIMIT_MS = 10_000;
    private static final int BUFFER_LIMIT_BYTES = 256 * 1024;

    private record Viewer(String username, WebSocketSession session, ScheduledFuture<?> expiry) {
    }

    private final JsonMapper json;
    private final ScheduledExecutorService expiries = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("live-expiry").daemon().factory());
    private final Map<String, Viewer> viewers = new ConcurrentHashMap<>();
    private final Deque<Alert> recent = new ArrayDeque<>();

    public LiveChannel(AlertReader reader, JsonMapper json) {
        super("live", reader);
        this.json = json;
    }

    @KafkaListener(topics = {KafkaTopics.THREAT_ALERTS, KafkaTopics.COMPLIANCE_VIOLATIONS},
            groupId = "alert-service-live-${random.uuid}")
    void onMessage(ConsumerRecord<String, String> message) {
        handle(message);
    }

    @Override
    protected void send(Alert alert) {
        synchronized (recent) { // together with afterConnectionEstablished: nobody misses an alert or gets it twice
            recent.addLast(alert);
            if (recent.size() > RECENT) {
                recent.removeFirst();
            }
            viewers.values().forEach(viewer -> show(viewer, alert));
        }
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        if (!(session.getPrincipal() instanceof JwtAuthenticationToken user)) {
            throw new IllegalStateException("WebSocket without a logged-in user"); // the security rules prevent this
        }
        Instant expires = user.getToken().getExpiresAt();
        // Checked only when connecting, so the connection must not outlive the token. The browser reconnects with a new one,
        // and the gateway checks again whether this person still has the role and isn't blocked
        ScheduledFuture<?> expiry = expiries.schedule(() -> close(session, new CloseStatus(4401, "Token expired")),
                expires != null ? Duration.between(Instant.now(), expires).toMillis() : 0, TimeUnit.MILLISECONDS);
        // Slow viewers must not hold up the others
        Viewer viewer = new Viewer(user.getName(),
                new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, BUFFER_LIMIT_BYTES), expiry);
        synchronized (recent) {
            viewers.put(session.getId(), viewer);
            recent.forEach(alert -> show(viewer, alert));
        }
    }

    private void show(Viewer viewer, Alert alert) {
        if (viewer.username().equals(alert.employee())) {
            return; // don't warn people about their own case
        }
        try {
            viewer.session().sendMessage(new TextMessage(json.writeValueAsString(alert)));
        } catch (IOException | RuntimeException e) {
            log.info("Closing the live connection of {}: {}", viewer.username(), e.toString());
            close(viewer.session(), CloseStatus.SESSION_NOT_RELIABLE);
        }
    }

    @Override
    public void handleMessage(WebSocketSession session, WebSocketMessage<?> message) {
        // One direction only: whatever a viewer sends is ignored
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable e) {
        close(session, CloseStatus.SERVER_ERROR);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Viewer viewer = viewers.remove(session.getId());
        if (viewer != null) {
            viewer.expiry().cancel(false);
        }
    }

    @Override
    public boolean supportsPartialMessages() {
        return false;
    }

    @Override
    public List<String> getSubProtocols() {
        return List.of(SUB_PROTOCOL);
    }

    @PreDestroy
    void stop() {
        expiries.shutdownNow();
    }

    private static void close(WebSocketSession session, CloseStatus status) {
        try {
            session.close(status);
        } catch (IOException e) {
            log.debug("Closing a live connection failed: {}", e.toString());
        }
    }
}
