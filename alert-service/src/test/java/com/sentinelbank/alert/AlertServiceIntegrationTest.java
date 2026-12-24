package com.sentinelbank.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.ThreatAlert;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/** A REAL Kafka, a REAL mail server and real WebSocket connections. Only Slack is a small fake web server. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false"
})
class AlertServiceIntegrationTest {

    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");
    private static final GenericContainer<?> MAILPIT =
            new GenericContainer<>("axllent/mailpit:v1.35.1").withExposedPorts(1025, 8025);
    private static final List<String> SLACK = new CopyOnWriteArrayList<>();
    private static final AtomicInteger SLACK_FAILURES = new AtomicInteger();
    private static final HttpServer FAKE_SLACK = startSlack();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    static {
        CompletableFuture.allOf(CompletableFuture.runAsync(KAFKA::start), CompletableFuture.runAsync(MAILPIT::start)).join();
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.mail.host", MAILPIT::getHost);
        registry.add("spring.mail.port", () -> MAILPIT.getMappedPort(1025));
        registry.add("sentinelbank.alerts.slack.webhook-url",
                () -> "http://localhost:" + FAKE_SLACK.getAddress().getPort() + "/secret");
    }

    @Autowired KafkaTemplate<Object, Object> kafka;
    @Autowired JsonMapper json;
    @MockitoBean JwtDecoder decoder;
    @Value("${local.server.port}") int port;

    /** Every test has its own employee and incident, so tests can't see each other's alerts. */
    String employee = "e" + UUID.randomUUID().toString().substring(0, 8) + ".teller";
    long incident = UUID.randomUUID().getMostSignificantBits() >>> 1;

    @BeforeEach
    void tokens() {
        when(decoder.decode(anyString())).thenThrow(new BadJwtException("unknown"));
        token("analyst", "sam.analyst", "SECURITY_ANALYST", Duration.ofMinutes(5));
        token("teller", "ravi.teller", "TELLER", Duration.ofMinutes(5));
    }

    @Test
    void incidentReachesEveryChannelOnceAndSlackLearnsNoName() throws Exception {
        Viewer viewer = connect("analyst");
        String message = incident();
        kafka.send(KafkaTopics.THREAT_ALERTS, employee, message);
        kafka.send(KafkaTopics.THREAT_ALERTS, employee, message); // delivered twice
        long marker = ++incident;
        kafka.send(KafkaTopics.THREAT_ALERTS, employee, incident()); // same key, so it comes after both

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
            assertThat(emails("subject:" + marker)).contains("\"messages_count\":1");
            assertThat(slack(marker)).hasSize(1);
            assertThat(viewer.about(marker)).hasSize(1);
        });
        long first = marker - 1;
        assertThat(emails("subject:" + first)).contains("\"messages_count\":1", "[CRITICAL] Incident " + first,
                "Employee: " + employee).doesNotContain("Subject\":\"" + employee);
        assertThat(slack(first)).singleElement().asString().contains("CRITICAL").doesNotContain(employee, "1000");
        assertThat(viewer.about(first)).singleElement().asString().contains(employee, "Viewed 1000 customer records");
    }

    @Test
    void complianceViolationsAreAnnouncedButNotTheirResolution() throws Exception {
        long id = incident;
        kafka.send(KafkaTopics.COMPLIANCE_VIOLATIONS, "system:compliance", compliance("COMPLIANCE_VIOLATION_RESOLVED", id - 1));
        kafka.send(KafkaTopics.COMPLIANCE_VIOLATIONS, "system:compliance", compliance("COMPLIANCE_VIOLATION", id));
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() ->
                assertThat(emails("subject:" + id)).contains("[HIGH] Compliance violation " + id));
        assertThat(emails("subject:" + (id - 1))).contains("\"messages_count\":0");
    }

    @Test
    void whenSlackFailsEmailStillWorksAndSlackIsTriedAgain() throws Exception {
        SLACK_FAILURES.set(2);
        kafka.send(KafkaTopics.THREAT_ALERTS, employee, incident());
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(slack(incident)).hasSize(1));
        assertThat(SLACK_FAILURES.get()).isNotPositive();
        assertThat(emails("subject:" + incident)).contains("\"messages_count\":1");
    }

    @Test
    void newViewerSeesRecentAlertsButNobodySeesTheirOwn() throws Exception {
        token("self", employee, "SECURITY_ANALYST", Duration.ofMinutes(5));
        Viewer first = connect("analyst");
        kafka.send(KafkaTopics.THREAT_ALERTS, employee, incident());
        await().atMost(Duration.ofSeconds(60)).until(() -> first.about(incident).size() == 1);

        Viewer late = connect("analyst");
        Viewer self = connect("self");
        await().atMost(Duration.ofSeconds(10)).until(() -> late.about(incident).size() == 1);
        assertThat(self.about(incident)).isEmpty();
    }

    @Test
    void connectionEndsWithTheToken() {
        token("short", "sam.analyst", "SECURITY_ANALYST", Duration.ofSeconds(2));
        Viewer viewer = connect("short");
        assertThat(viewer.closed).succeedsWithin(Duration.ofSeconds(15)).isEqualTo(4401);
    }

    @Test
    void onlyTheSecurityTeamMayWatchAndOnlyFromOurWebPortal() {
        assertThatThrownBy(() -> connect("teller")).hasStackTraceContaining("status code 403");
        assertThatThrownBy(() -> connect("nonsense")).hasStackTraceContaining("status code 401");
        assertThatThrownBy(() -> connect("analyst", "http://evil.example")).hasStackTraceContaining("status code 403");
        connect("analyst", "http://localhost:3000");
    }

    // ------------------------------------------------------------ helpers

    private String incident() {
        return json.writeValueAsString(new ThreatAlert(UUID.randomUUID(), incident, Instant.now(), employee, "CRITICAL", 90,
                true, List.of(new ThreatAlert.Reason("MASS_DOWNLOAD", 45, "Viewed 1000 customer records within 10 minutes",
                        Instant.now()))));
    }

    private String compliance(String action, long id) {
        return json.writeValueAsString(new UserActivityEvent(UUID.randomUUID(), "compliance-service", Instant.now(), null,
                null, "system:compliance", action, "employee", employee, null, "SUCCESS", Map.of("violationId", id,
                        "rule", "SEPARATION_OF_DUTIES", "severity", "HIGH", "description", "Has both A and B")));
    }

    private void token(String value, String username, String role, Duration lifetime) {
        Jwt jwt = Jwt.withTokenValue(value).header("alg", "none").claim("preferred_username", username)
                .claim("realm_access", Map.of("roles", List.of("EMPLOYEE", role)))
                .issuedAt(Instant.now()).expiresAt(Instant.now().plus(lifetime)).build();
        org.mockito.Mockito.doReturn(jwt).when(decoder).decode(value);
    }

    /** Search result, followed by the text of the first email found. */
    private static String emails(String query) throws Exception {
        String api = "http://" + MAILPIT.getHost() + ":" + MAILPIT.getMappedPort(8025);
        String found = HTTP.send(HttpRequest.newBuilder(URI.create(api + "/api/v1/search?query=" + query)).build(),
                HttpResponse.BodyHandlers.ofString()).body();
        java.util.regex.Matcher id = java.util.regex.Pattern.compile("\"ID\":\"([^\"]+)\"").matcher(found);
        return id.find() ? found + HTTP.send(HttpRequest.newBuilder(URI.create(api + "/view/" + id.group(1) + ".txt")).build(),
                HttpResponse.BodyHandlers.ofString()).body() : found;
    }

    private static List<String> slack(long incident) {
        return SLACK.stream().filter(text -> text.contains("Incident " + incident + ":")).toList();
    }

    private Viewer connect(String token) {
        return connect(token, null);
    }

    private Viewer connect(String token, String origin) {
        Viewer viewer = new Viewer();
        WebSocket.Builder builder = HTTP.newWebSocketBuilder().header("Authorization", "Bearer " + token);
        if (origin != null) {
            builder.header("Origin", origin);
        }
        builder.buildAsync(URI.create("ws://localhost:" + port + "/api/alerts/live"), viewer).join();
        return viewer;
    }

    private static final class Viewer implements WebSocket.Listener {

        final List<String> messages = new CopyOnWriteArrayList<>();
        final CompletableFuture<Integer> closed = new CompletableFuture<>();
        private final StringBuilder part = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            part.append(data);
            if (last) {
                messages.add(part.toString());
                part.setLength(0);
            }
            socket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket socket, int status, String reason) {
            closed.complete(status);
            return null;
        }

        List<String> about(long incident) {
            return messages.stream().filter(m -> m.contains("Incident " + incident + "\"")).toList();
        }
    }

    private static HttpServer startSlack() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/secret", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                boolean fail = SLACK_FAILURES.getAndDecrement() > 0;
                if (!fail) {
                    SLACK.add(body);
                }
                exchange.sendResponseHeaders(fail ? 503 : 200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
