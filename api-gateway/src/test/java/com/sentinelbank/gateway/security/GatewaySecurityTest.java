package com.sentinelbank.gateway.security;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

import com.sentinelbank.gateway.filter.CorrelationIdFilter;

import reactor.core.publisher.Mono;

/**
 * Tests the real security rules of the gateway.
 * mockJwt() stands in for a Keycloak token, so no Keycloak, Eureka or Redis is needed.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "sentinelbank.events.enabled=false", // never publish test events to a real local Kafka
        "management.prometheus.metrics.export.enabled=true",
        "sentinelbank.metrics.token=test-metrics-token",
        "REDIS_PASSWORD=test-only"
})
class GatewaySecurityTest {

    @Autowired
    private ApplicationContext context;

    @MockitoBean // no Redis needed
    private BlockedUserChecker blockedUsers;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        when(blockedUsers.isBlocked(anyString())).thenReturn(Mono.just(false));
        client = WebTestClient.bindToApplicationContext(context)
                .apply(springSecurity())
                .configureClient()
                .build();
    }

    @Test
    void infoEndpointIsPublic() {
        client.get().uri("/actuator/info").exchange()
                .expectStatus().isOk();
    }

    @Test
    void requestWithoutTokenGets401WithJsonAndCorrelationId() {
        client.get().uri("/api/banking/accounts").exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueMatches(HttpHeaders.WWW_AUTHENTICATE, "Bearer.*")
                .expectHeader().exists(CorrelationIdFilter.HEADER)
                .expectBody()
                .jsonPath("$.error").isEqualTo("unauthorized")
                .jsonPath("$.correlationId").isNotEmpty();
    }

    @Test
    void auditorCannotUseBankingRoutes() {
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_AUDITOR")))
                .get().uri("/api/banking/accounts").exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.error").isEqualTo("forbidden");
    }

    @Test
    void tellerCannotReadAuditLogs() {
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_TELLER")))
                .get().uri("/api/audit/logs").exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void blockedEmployeeIsTurnedAwayEvenWithAValidTokenAndTheRightRole() {
        when(blockedUsers.isBlocked("user")).thenReturn(Mono.just(true)); // mockJwt()'s default username

        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_TELLER")))
                .get().uri("/api/banking/accounts").exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.error").isEqualTo("access_suspended");
    }

    @Test
    void unknownPathsAreDeniedByDefaultEvenForAdmins() {
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .get().uri("/api/something-new").exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void gatewayManagementEndpointIsNotExposed() {
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .get().uri("/actuator/gateway/routes").exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void metricsAreOnlyForPrometheus() {
        client.get().uri("/actuator/prometheus").exchange().expectStatus().isUnauthorized();
        client.get().uri("/actuator/prometheus").header("Authorization", "Bearer wrong").exchange()
                .expectStatus().isUnauthorized();
        client.get().uri("/actuator/prometheus").header("Authorization", "Bearer test-metrics-token").exchange()
                .expectStatus().isOk();
    }

    @Test
    void auditorCannotWatchLiveAlerts() {
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_AUDITOR")))
                .get().uri("/api/alerts/live").exchange()
                .expectStatus().isForbidden();
    }
}
