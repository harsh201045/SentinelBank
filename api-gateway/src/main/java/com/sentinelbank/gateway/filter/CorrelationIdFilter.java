package com.sentinelbank.gateway.filter;

import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import com.sentinelbank.gateway.security.AuthenticatedUserFilter;

import reactor.core.publisher.Mono;

/**
 * Gives every request a Correlation ID and logs one line per request.
 *
 * Why: one user action can pass through several services (gateway, banking,
 * audit, threat detection). With the same ID on every hop, the security team
 * can follow that one action across all logs.
 *
 * Why a WebFilter (not a Gateway GlobalFilter): Spring Security runs BEFORE
 * gateway filters. A GlobalFilter would never see requests that security
 * rejected (401/403), yet those are exactly the ones a security team cares
 * about most. As a WebFilter with the highest priority, this runs before
 * security, so every request is tagged and logged.
 *
 * Security: a client may send its own X-Correlation-Id, but only if it looks
 * safe (letters, digits, dashes). Anything else is replaced, so nobody can
 * inject fake lines into our audit logs (log injection).
 */
@Component
public class CorrelationIdFilter implements WebFilter, Ordered {

    public static final String HEADER = "X-Correlation-Id";
    public static final String CLIENT_IP_HEADER = "X-Client-Ip";

    private static final Logger log = LoggerFactory.getLogger(CorrelationIdFilter.class);
    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    /** Responses that are security events get logged as WARN, so they stand out. */
    private static final Set<Integer> SECURITY_STATUSES = Set.of(401, 403, 429);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String incoming = exchange.getRequest().getHeaders().getFirst(HEADER);
        String correlationId = isSafe(incoming) ? incoming : UUID.randomUUID().toString();
        long startNanos = System.nanoTime();

        // Pass the ID on to the downstream service, with the caller's IP address.
        // "set" overwrites whatever the client sent, so nobody can fake their address.
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.set(HEADER, correlationId);
                    headers.set(CLIENT_IP_HEADER, clientIp(exchange.getRequest()));
                })
                .build();
        ServerWebExchange mutated = exchange.mutate().request(request).build();

        // ...and send it back to the client, so a user can quote it in a support ticket.
        mutated.getResponse().getHeaders().set(HEADER, correlationId);

        return chain.filter(mutated)
                .doFinally(signal -> logRequest(mutated, correlationId, startNanos));
    }

    private void logRequest(ServerWebExchange exchange, String correlationId, long startNanos) {
        ServerHttpRequest request = exchange.getRequest();
        HttpStatusCode status = exchange.getResponse().getStatusCode();
        int statusValue = status != null ? status.value() : 0;
        long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
        String user = exchange.getAttributeOrDefault(AuthenticatedUserFilter.USER_ATTRIBUTE, "anonymous");

        // Raw (still-encoded) path: decoded paths could contain line breaks
        String line = "correlationId={} user={} method={} path={} status={} durationMs={} clientIp={}";
        Object[] args = {correlationId, user, request.getMethod(), request.getURI().getRawPath(),
                statusValue, durationMs, clientIp(request)};

        if (SECURITY_STATUSES.contains(statusValue)) {
            log.warn(line, args);
        } else {
            log.info(line, args);
        }
    }

    static String clientIp(ServerHttpRequest request) {
        return request.getRemoteAddress() != null
                ? request.getRemoteAddress().getAddress().getHostAddress()
                : "unknown";
    }

    static boolean isSafe(String id) {
        return id != null && SAFE_ID.matcher(id).matches();
    }

    /** Run before every other filter, including Spring Security. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
