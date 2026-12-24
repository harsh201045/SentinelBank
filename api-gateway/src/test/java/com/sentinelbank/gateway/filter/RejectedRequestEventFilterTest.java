package com.sentinelbank.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.InetSocketAddress;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.gateway.security.AuthenticatedUserFilter;
import com.sentinelbank.gateway.security.BlockedUserFilter;

import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.json.JsonMapper;

class RejectedRequestEventFilterTest {

    private final JsonMapper json = JsonMapper.builder().build();
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final RejectedRequestEventFilter filter =
            new RejectedRequestEventFilter(kafka, json, Schedulers.immediate());

    @BeforeEach
    void setUp() {
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
    }

    @Test
    void publishesAnEventWhenTheGatewayDeniesAnEmployee() {
        run("neha.auditor", HttpStatus.FORBIDDEN, false);

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(kafka).send(eq("user-activity"), eq("neha.auditor"), payload.capture());
        UserActivityEvent event = json.readValue(payload.getValue(), UserActivityEvent.class);
        assertThat(event.action()).isEqualTo("ACCESS_DENIED");
        assertThat(event.outcome()).isEqualTo("DENIED");
        assertThat(event.source()).isEqualTo("api-gateway");
        assertThat(event.clientIp()).isEqualTo("10.2.3.4");
        // The query string can contain a PAN, so it must not be in the event
        assertThat(event.resourceId()).isEqualTo("GET /api/banking/customers/search");
    }

    @Test
    void ignoresDenialsThatCameFromAService() {
        run("ravi.teller", HttpStatus.FORBIDDEN, true);
        verify(kafka, never()).send(any(), any(), any());
    }

    @Test
    void ignoresUnauthenticatedAndSuccessfulRequests() {
        run(null, HttpStatus.UNAUTHORIZED, false);
        run("ravi.teller", HttpStatus.OK, false);
        verify(kafka, never()).send(any(), any(), any());
    }

    @Test
    void reportsRateLimitingOncePerEmployeePerMinute() {
        for (int i = 0; i < 50; i++) {
            run("ravi.teller", HttpStatus.TOO_MANY_REQUESTS, false);
        }
        run("anita.loans", HttpStatus.TOO_MANY_REQUESTS, false);

        verify(kafka, times(1)).send(eq("user-activity"), eq("ravi.teller"), anyString());
        verify(kafka, times(1)).send(eq("user-activity"), eq("anita.loans"), anyString());
    }

    @Test
    void reportsABlockedEmployeeTryingAgain() {
        for (int i = 0; i < 5; i++) {
            MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/banking/x").build());
            exchange.getAttributes().put(AuthenticatedUserFilter.USER_ATTRIBUTE, "ravi.teller");
            exchange.getAttributes().put(BlockedUserFilter.BLOCKED_ATTRIBUTE, true);
            filter.filter(exchange, ex -> Mono.fromRunnable(
                    () -> ex.getResponse().setStatusCode(HttpStatus.FORBIDDEN))).block();
        }
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(kafka, times(1)).send(eq("user-activity"), eq("ravi.teller"), payload.capture());
        assertThat(payload.getValue()).contains("BLOCKED_USER_REQUEST");
    }

    private void run(String user, HttpStatus status, boolean answeredByService) {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/banking/customers/search?pan=AKRPS4821K")
                        .remoteAddress(new InetSocketAddress("10.2.3.4", 50000)).build());
        if (user != null) {
            exchange.getAttributes().put(AuthenticatedUserFilter.USER_ATTRIBUTE, user);
        }
        if (answeredByService) {
            ServerWebExchangeUtils.setAlreadyRouted(exchange);
        }
        filter.filter(exchange, ex -> Mono.fromRunnable(() -> ex.getResponse().setStatusCode(status))).block();
    }
}
