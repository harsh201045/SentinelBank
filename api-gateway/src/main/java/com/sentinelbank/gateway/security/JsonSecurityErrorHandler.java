package com.sentinelbank.gateway.security;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import com.sentinelbank.gateway.filter.CorrelationIdFilter;

import reactor.core.publisher.Mono;

/**
 * Returns clean JSON for 401 (not logged in) and 403 (logged in, but not allowed).
 *
 * Security: the response never includes the exception message, so an attacker
 * learns nothing about why their token failed (expired? wrong signature? wrong
 * issuer?). The real reason is only in the server logs.
 */
@Component
public class JsonSecurityErrorHandler implements ServerAuthenticationEntryPoint, ServerAccessDeniedHandler {

    @Override
    public Mono<Void> commence(ServerWebExchange exchange, AuthenticationException ex) {
        // RFC 6750: tell the client a Bearer token is expected
        exchange.getResponse().getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"sentinelbank\"");
        return write(exchange, HttpStatus.UNAUTHORIZED, "unauthorized",
                "A valid access token is required.");
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, AccessDeniedException ex) {
        return write(exchange, HttpStatus.FORBIDDEN, "forbidden",
                "You do not have permission to access this resource.");
    }

    /** Blocked by threat detection. Says that, but not what gave them away. */
    Mono<Void> accessSuspended(ServerWebExchange exchange) {
        return write(exchange, HttpStatus.FORBIDDEN, "access_suspended",
                "Your access is suspended. Please contact the security team.");
    }

    private Mono<Void> write(ServerWebExchange exchange, HttpStatus status, String error, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        // Every value here is either a constant or already validated (the correlation ID),
        // so building the JSON by hand is safe.
        String correlationId = response.getHeaders().getFirst(CorrelationIdFilter.HEADER);
        String body = """
                {"status":%d,"error":"%s","message":"%s","correlationId":"%s","timestamp":"%s"}"""
                .formatted(status.value(), error, message,
                        correlationId != null ? correlationId : "", Instant.now());

        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }
}
