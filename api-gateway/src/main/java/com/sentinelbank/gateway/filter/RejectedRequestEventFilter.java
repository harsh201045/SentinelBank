package com.sentinelbank.gateway.filter;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.gateway.security.AuthenticatedUserFilter;
import com.sentinelbank.gateway.security.BlockedUserFilter;

import jakarta.annotation.PreDestroy;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes an activity event when the GATEWAY ITSELF turns a logged-in employee away:
 * 403 (wrong role for this route, or blocked by threat detection) or 429 (too many requests).
 *
 * Those requests never reach a service, so no service can report them. Requests that
 * were passed on are not published here: the service records them, with more detail.
 *
 * Not published:
 *  - 401s. Nobody is identified, and anyone on the network could fill the permanent
 *    audit log with junk. They are still in the gateway's log (WARN).
 *  - More than one 429, or one request while blocked, per employee per minute, for the same reason.
 *
 * Best effort: the gateway has no database, so no outbox. If Kafka is down, the event
 * is only in the gateway's log. The employee was refused either way.
 */
@Component
@ConditionalOnProperty(name = "sentinelbank.events.enabled", havingValue = "true")
public class RejectedRequestEventFilter implements WebFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(RejectedRequestEventFilter.class);

    private static final String SOURCE = "api-gateway";
    private static final Duration REPEAT_INTERVAL = Duration.ofMinutes(1);

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;
    private final Scheduler scheduler;
    private final Map<String, Instant> lastEvent = new ConcurrentHashMap<>();

    // kafka.send() can block while Kafka is down. The gateway's few request threads must never
    // wait for that, so sending gets one thread of its own, with a limited queue.
    @Autowired
    public RejectedRequestEventFilter(KafkaTemplate<String, String> kafka, JsonMapper json) {
        this(kafka, json, Schedulers.newBoundedElastic(1, 1000, "activity-events"));
    }

    RejectedRequestEventFilter(KafkaTemplate<String, String> kafka, JsonMapper json, Scheduler scheduler) {
        this.kafka = kafka;
        this.json = json;
        this.scheduler = scheduler;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return chain.filter(exchange).doFinally(signal -> publishIfRejected(exchange));
    }

    private void publishIfRejected(ServerWebExchange exchange) {
        HttpStatusCode status = exchange.getResponse().getStatusCode();
        String user = exchange.getAttribute(AuthenticatedUserFilter.USER_ATTRIBUTE);
        if (status == null || user == null || ServerWebExchangeUtils.isAlreadyRouted(exchange)) {
            return;
        }
        switch (status.value()) {
            case 403 -> {
                if (exchange.getAttribute(BlockedUserFilter.BLOCKED_ATTRIBUTE) != null) {
                    publishOncePerMinute(exchange, user, "BLOCKED_USER_REQUEST", "USER_BLOCKED");
                } else {
                    publish(exchange, user, "ACCESS_DENIED", "MISSING_ROLE");
                }
            }
            case 429 -> publishOncePerMinute(exchange, user, "RATE_LIMITED", "TOO_MANY_REQUESTS");
            default -> { }
        }
    }

    private void publishOncePerMinute(ServerWebExchange exchange, String user, String action, String reason) {
        Instant now = Instant.now();
        // compute() is atomic: of several simultaneous requests, only one gets its own "now" stored
        boolean first = lastEvent.compute(action + ":" + user, (key, last) ->
                last == null || last.plus(REPEAT_INTERVAL).isBefore(now) ? now : last) == now;
        if (first) {
            publish(exchange, user, action, reason);
        }
    }

    private void publish(ServerWebExchange exchange, String user, String action, String reason) {
        ServerHttpRequest request = exchange.getRequest();
        String correlationId = exchange.getResponse().getHeaders().getFirst(CorrelationIdFilter.HEADER);
        UserActivityEvent event = new UserActivityEvent(UUID.randomUUID(), SOURCE, Instant.now(), correlationId,
                CorrelationIdFilter.clientIp(request), user, action, "endpoint",
                request.getMethod() + " " + request.getURI().getRawPath(), null, "DENIED", Map.of("reason", reason));
        try {
            scheduler.schedule(() -> send(event));
        } catch (RuntimeException e) { // queue full
            logLost(event, e);
        }
    }

    private void send(UserActivityEvent event) {
        try {
            kafka.send(KafkaTopics.USER_ACTIVITY, event.actor(), json.writeValueAsString(event))
                    .whenComplete((result, e) -> {
                        if (e != null) {
                            logLost(event, e);
                        }
                    });
        } catch (RuntimeException e) {
            logLost(event, e);
        }
    }

    private static void logLost(UserActivityEvent event, Throwable e) {
        log.error("Activity event not sent to Kafka: action={} correlationId={} cause={}",
                event.action(), event.correlationId(), e.toString());
    }

    @PreDestroy
    void stop() {
        scheduler.dispose();
    }

    /** Right after CorrelationIdFilter, and still outside Spring Security, so it sees what security rejected. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
