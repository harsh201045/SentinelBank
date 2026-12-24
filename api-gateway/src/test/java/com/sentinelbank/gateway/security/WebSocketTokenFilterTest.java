package com.sentinelbank.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import reactor.core.publisher.Mono;

class WebSocketTokenFilterTest {

    private static final String PROTOCOLS = "Sec-WebSocket-Protocol";

    @Test
    void movesTheTokenOutOfTheProtocolList() {
        HttpHeaders headers = filter(MockServerHttpRequest.get("/api/alerts/live").header("Upgrade", "websocket")
                .header(PROTOCOLS, "sentinelbank.alerts.v1, bearer.abc.def-_x"));
        assertThat(headers.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer abc.def-_x");
        assertThat(headers.get(PROTOCOLS)).containsExactly("sentinelbank.alerts.v1");
    }

    @Test
    void leavesEverythingElseAlone() {
        assertThat(filter(MockServerHttpRequest.get("/api/audit/logs").header(PROTOCOLS, "bearer.abc"))
                .getFirst(HttpHeaders.AUTHORIZATION)).isNull(); // not a WebSocket
        assertThat(filter(MockServerHttpRequest.get("/api/alerts/live").header("Upgrade", "websocket")
                .header(HttpHeaders.AUTHORIZATION, "Bearer real").header(PROTOCOLS, "bearer.other"))
                .getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer real");
    }

    private static HttpHeaders filter(MockServerHttpRequest.BaseBuilder<?> request) {
        AtomicReference<HttpHeaders> passedOn = new AtomicReference<>();
        new WebSocketTokenFilter().filter(MockServerWebExchange.from(request), exchange -> {
            passedOn.set(exchange.getRequest().getHeaders());
            return Mono.empty();
        }).block();
        return passedOn.get();
    }
}
