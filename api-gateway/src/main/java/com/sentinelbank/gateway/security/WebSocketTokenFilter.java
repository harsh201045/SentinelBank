package com.sentinelbank.gateway.security;

import java.util.Arrays;
import java.util.List;

import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import reactor.core.publisher.Mono;

/**
 * Browsers can't set an Authorization header on a WebSocket. They can only name "sub-protocols", so the
 * web page sends its token as one of those:
 *
 *   new WebSocket(url, ["sentinelbank.alerts.v1", "bearer." + accessToken])
 *
 * This filter moves the token into the Authorization header. From here on, it is a request like any other:
 * same token check, same roles, same blocklist. The token is not put in the URL, because URLs end up in logs.
 */
@Component
public class WebSocketTokenFilter implements WebFilter, Ordered {

    private static final String PROTOCOLS = "Sec-WebSocket-Protocol";
    private static final String PREFIX = "bearer.";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        HttpHeaders headers = exchange.getRequest().getHeaders();
        if (!"websocket".equalsIgnoreCase(headers.getUpgrade()) || headers.getFirst(HttpHeaders.AUTHORIZATION) != null) {
            return chain.filter(exchange);
        }
        List<String> protocols = headers.getOrEmpty(PROTOCOLS).stream()
                .flatMap(value -> Arrays.stream(value.split(","))).map(String::trim).toList();
        String token = protocols.stream().filter(p -> p.startsWith(PREFIX)).findFirst().orElse(null);
        if (token == null) {
            return chain.filter(exchange);
        }
        List<String> others = protocols.stream().filter(p -> !p.startsWith(PREFIX)).toList();
        ServerHttpRequest request = exchange.getRequest().mutate().headers(changed -> {
            changed.setBearerAuth(token.substring(PREFIX.length()));
            if (others.isEmpty()) {
                changed.remove(PROTOCOLS);
            } else {
                changed.set(PROTOCOLS, String.join(",", others));
            }
        }).build();
        return chain.filter(exchange.mutate().request(request).build());
    }

    /** Before Spring Security, after the correlation ID and the rejected-request filter. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 2;
    }
}
