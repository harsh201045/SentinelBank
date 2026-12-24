package com.sentinelbank.gateway.filter;

import static com.sentinelbank.gateway.filter.CorrelationIdFilter.HEADER;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;

import reactor.core.publisher.Mono;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @Test
    void generatesIdWhenClientSendsNone() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/banking/accounts").build());

        String forwardedId = runFilter(exchange);

        assertThat(UUID.fromString(forwardedId)).isNotNull();
        assertThat(exchange.getResponse().getHeaders().getFirst(HEADER)).isEqualTo(forwardedId);
    }

    @Test
    void keepsSafeIdFromClient() {
        String clientId = "trace-12345678";
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/audit/logs").header(HEADER, clientId).build());

        assertThat(runFilter(exchange)).isEqualTo(clientId);
    }

    @Test
    void replacesUnsafeIdToPreventLogInjection() {
        String malicious = "abc status=200 user=admin";
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/audit/logs").header(HEADER, malicious).build());

        String forwardedId = runFilter(exchange);

        assertThat(forwardedId).isNotEqualTo(malicious);
        assertThat(UUID.fromString(forwardedId)).isNotNull();
    }

    @Test
    void replacesAFakedClientIpWithTheRealOne() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/banking/accounts")
                        .remoteAddress(new java.net.InetSocketAddress("10.2.3.4", 50000))
                        .header(CorrelationIdFilter.CLIENT_IP_HEADER, "1.1.1.1").build());
        AtomicReference<ServerWebExchange> next = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            next.set(ex);
            return Mono.empty();
        }).block();

        assertThat(next.get().getRequest().getHeaders().get(CorrelationIdFilter.CLIENT_IP_HEADER))
                .containsExactly("10.2.3.4");
    }

    @Test
    void rejectsTooShortAndTooLongIds() {
        assertThat(CorrelationIdFilter.isSafe("short")).isFalse();
        assertThat(CorrelationIdFilter.isSafe("a".repeat(65))).isFalse();
        assertThat(CorrelationIdFilter.isSafe(null)).isFalse();
    }

    /** Runs the filter and returns the correlation ID the next filter would receive. */
    private String runFilter(MockServerWebExchange exchange) {
        AtomicReference<ServerWebExchange> next = new AtomicReference<>();
        WebFilterChain chain = ex -> {
            next.set(ex);
            return Mono.empty();
        };
        filter.filter(exchange, chain).block();
        return next.get().getRequest().getHeaders().getFirst(HEADER);
    }
}
