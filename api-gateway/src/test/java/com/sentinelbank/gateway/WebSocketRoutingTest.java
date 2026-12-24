package com.sentinelbank.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.sentinelbank.gateway.security.BlockedUserChecker;

import io.netty.handler.codec.http.HttpHeaders;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;
import reactor.netty.http.server.WebsocketServerSpec;

/** A real WebSocket through the running gateway to a small fake alert service, connected the way a browser does it. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "sentinelbank.events.enabled=false",
        "REDIS_PASSWORD=test-only"
})
class WebSocketRoutingTest {

    private static final AtomicReference<HttpHeaders> RECEIVED = new AtomicReference<>();
    private static final DisposableServer ALERT_SERVICE = HttpServer.create().port(0).route(routes ->
            routes.ws("/api/alerts/live", (in, out) -> {
                RECEIVED.set(in.headers());
                return out.sendString(Mono.just("an alert"));
            }, WebsocketServerSpec.builder().protocols("sentinelbank.alerts.v1").build())).bindNow();

    @DynamicPropertySource
    static void route(DynamicPropertyRegistry registry) {
        String route = "spring.cloud.gateway.server.webflux.routes[0].";
        registry.add(route + "id", () -> "alerts");
        registry.add(route + "uri", () -> "http://localhost:" + ALERT_SERVICE.port());
        registry.add(route + "predicates[0]", () -> "Path=/api/alerts/**");
    }

    @MockitoBean ReactiveJwtDecoder decoder;
    @MockitoBean BlockedUserChecker blockedUsers;
    @Value("${local.server.port}") int port;

    @Test
    void browserConnectsWithItsTokenAsSubProtocol() {
        when(blockedUsers.isBlocked(anyString())).thenReturn(Mono.just(false));
        when(decoder.decode("abc.def")).thenReturn(Mono.just(Jwt.withTokenValue("abc.def").header("alg", "none")
                .claim("preferred_username", "sam.analyst").claim("realm_access", Map.of("roles", java.util.List.of("SECURITY_ANALYST")))
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build()));

        CompletableFuture<String> message = new CompletableFuture<>();
        WebSocket socket = HttpClient.newHttpClient().newWebSocketBuilder()
                .header("Origin", "http://localhost:3000")
                .subprotocols("sentinelbank.alerts.v1", "bearer.abc.def")
                .buildAsync(URI.create("ws://localhost:" + port + "/api/alerts/live"), new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        message.complete(data.toString());
                        return null;
                    }
                }).join();

        assertThat(message).succeedsWithin(java.time.Duration.ofSeconds(10)).isEqualTo("an alert");
        assertThat(socket.getSubprotocol()).isEqualTo("sentinelbank.alerts.v1"); // the token is not repeated to anyone
        assertThat(RECEIVED.get().get("Authorization")).isEqualTo("Bearer abc.def");
        assertThat(RECEIVED.get().get("Sec-WebSocket-Protocol")).isEqualTo("sentinelbank.alerts.v1");
        assertThat(RECEIVED.get().get("Origin")).isEqualTo("http://localhost:3000"); // the alert service checks it
    }
}
