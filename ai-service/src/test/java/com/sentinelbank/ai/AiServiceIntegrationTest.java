package com.sentinelbank.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.RecordComponent;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;

import com.sentinelbank.ai.search.IndexedEvent;
import com.sentinelbank.ai.search.LogQuery;
import com.sentinelbank.ai.search.SearchIndex;
import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.ThreatAlert;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * REAL Elasticsearch and Kafka, and our real AI client talking to a fake provider: a small web server
 * in this test that records what we send and answers what the test tells it to. No key needed.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "spring.cloud.loadbalancer.enabled=false",
        "spring.elasticsearch.password=test-only",
        "sentinelbank.ai.api-key=test-key",
        "sentinelbank.ai.questions-per-minute=3"
})
class AiServiceIntegrationTest {

    private static final GenericContainer<?> ELASTIC =
            new GenericContainer<>("docker.elastic.co/elasticsearch/elasticsearch:9.5.7")
                    .withEnv(Map.of("discovery.type", "single-node", "ELASTIC_PASSWORD", "test-only",
                            "xpack.security.http.ssl.enabled", "false", "xpack.ml.enabled", "false",
                            "ES_JAVA_OPTS", "-Xms512m -Xmx512m"))
                    .withExposedPorts(9200)
                    .waitingFor(Wait.forHttp("/_cluster/health").forPort(9200).withBasicCredentials("elastic", "test-only")
                            .withStartupTimeout(Duration.ofMinutes(3)));
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final List<JsonNode> SENT_TO_AI = new CopyOnWriteArrayList<>();
    private static final Queue<String> AI_ANSWERS = new ConcurrentLinkedQueue<>();
    private static final List<String> THREAT_SERVICE_TOKENS = new CopyOnWriteArrayList<>();
    private static final HttpServer FAKES = startFakes();

    static {
        CompletableFuture.allOf(CompletableFuture.runAsync(ELASTIC::start), CompletableFuture.runAsync(KAFKA::start)).join();
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.elasticsearch.uris", () -> "http://" + ELASTIC.getHost() + ":" + ELASTIC.getMappedPort(9200));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("sentinelbank.ai.base-url", () -> "http://localhost:" + FAKES.getAddress().getPort());
        registry.add("sentinelbank.ai.threat-service-url", () -> "http://localhost:" + FAKES.getAddress().getPort());
    }

    @Autowired WebApplicationContext context;
    @Autowired KafkaTemplate<Object, Object> kafka;
    @Autowired SearchIndex index;
    @Autowired JsonMapper json;

    MockMvc mvc;
    /** Every test has its own employee, so tests can't see each other's events. */
    String employee = "e" + UUID.randomUUID().toString().substring(0, 8) + ".teller";
    JwtRequestPostProcessor analyst = user("a" + UUID.randomUUID(), "SECURITY_ANALYST");

    @BeforeEach
    void reset() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        SENT_TO_AI.clear();
        AI_ANSWERS.clear();
        THREAT_SERVICE_TOKENS.clear();
    }

    // ------------------------------------------------------------ questions about the log

    @Test
    void whoAccessedVipAccountsAfterTenPm() throws Exception {
        activity("VIEW_ACCOUNT", "SB10010003", local("2026-12-22T23:15"), Map.of("vip", true));   // the one
        activity("VIEW_ACCOUNT", "SB10010003", local("2026-12-23T02:00"), Map.of("vip", true));   // also at night
        activity("VIEW_ACCOUNT", "SB10010003", local("2026-12-23T11:00"), Map.of("vip", true));   // by day
        activity("VIEW_ACCOUNT", "SB10010001", local("2026-12-22T23:16"), Map.of("vip", false));  // no VIP
        activity("VIEW_ACCOUNT", "SB10010003", local("2026-12-14T23:00"), Map.of("vip", true));   // last week
        activity("VIEW_CUSTOMER", "C1003", local("2026-12-22T23:17"), Map.of("vip", true));       // no account
        waitUntilIndexed(6);

        AI_ANSWERS.add(filters(Map.of("actions", List.of("VIEW_ACCOUNT"), "actors", List.of("EMPLOYEE_1"), "vipOnly", true,
                "from", "2026-12-21T00:00", "to", "2026-12-28T00:00", "dailyFrom", "22:00", "dailyTo", "06:00")));
        AI_ANSWERS.add("EMPLOYEE_1 opened the VIP account RECORD_1 twice at night.");

        ask(analyst, "Did " + employee + " access VIP accounts after 10 PM this week?").andExpect(status().isOk())
                .andExpect(jsonPath("$.result.total").value(2))
                .andExpect(jsonPath("$.result.byEmployee['" + employee + "']").value(2))
                .andExpect(jsonPath("$.result.events[0].resourceId").value("SB10010003"))
                .andExpect(jsonPath("$.filters.actors[0]").value(employee))
                .andExpect(jsonPath("$.answer").value(employee + " opened the VIP account SB10010003 twice at night."));

        // Nothing that identifies a person or an account left the bank
        assertThat(SENT_TO_AI).hasSize(2).allSatisfy(request ->
                assertThat(request.toString()).doesNotContain(employee, "SB10010003", "10.0.0.7", "secret free text"));
        JsonNode first = SENT_TO_AI.getFirst();
        assertThat(first.get("model").asString()).isEqualTo("openai/gpt-oss-120b");
        assertThat(first.at("/response_format/json_schema/strict").asBoolean()).isTrue();
        assertThat(first.at("/response_format/json_schema/schema/properties").propertyNames()).containsExactlyInAnyOrderElementsOf(
                Arrays.stream(LogQuery.class.getRecordComponents()).map(RecordComponent::getName).toList());

        // ...and the question itself is now in the log
        await().atMost(Duration.ofSeconds(20)).until(() -> count("action", "AI_LOG_SEARCH") > 0);
    }

    @Test
    void noMatchesNeedNoSecondCall() throws Exception {
        AI_ANSWERS.add(filters(Map.of("actors", List.of("nobody.here"))));
        ask(analyst, "What did nobody.here do?").andExpect(status().isOk())
                .andExpect(jsonPath("$.result.total").value(0))
                .andExpect(jsonPath("$.answer").value("No matching events found."));
        assertThat(SENT_TO_AI).hasSize(1);
    }

    @Test
    void questionsThatAreNotAboutTheLogAreRefused() throws Exception {
        AI_ANSWERS.add(filters(Map.of("answerable", false, "interpretation", "The log has no weather data.")));
        ask(analyst, "How is the weather in Pune?").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("question_not_answerable"))
                .andExpect(jsonPath("$.message").value("The log has no weather data."));
    }

    @Test
    void whenTheAiFailsAfterTheSearchTheEventsAreStillShown() throws Exception {
        activity("VIEW_CUSTOMER", "C1001", Instant.now(), Map.of());
        waitUntilIndexed(1);
        AI_ANSWERS.add(filters(Map.of("actors", List.of("EMPLOYEE_1"))));
        ask(analyst, "What did " + employee + " do?").andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").doesNotExist()).andExpect(jsonPath("$.result.total").value(1));
    }

    @Test
    void whenTheAiIsDownOrAnswersNonsenseItSaysSo() throws Exception {
        ask(analyst, "Who was refused access today?").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("ai_unavailable"));
        AI_ANSWERS.add("this is not JSON");
        ask(analyst, "Who was refused access today?").andExpect(status().isServiceUnavailable());
        AI_ANSWERS.add(filters(Map.of("from", "yesterday")));
        ask(analyst, "Who was refused access today?").andExpect(status().isServiceUnavailable());

        // Fourth question within a minute (the limit is 3 in this test)
        ask(analyst, "Who was refused access today?").andExpect(status().isTooManyRequests());
    }

    // ------------------------------------------------------------ incidents and risk

    @Test
    void anIncidentIsSummarizedAsSoonAsItOpens() throws Exception {
        AI_ANSWERS.add("EMPLOYEE_1 downloaded customer records.\nCheck next:\nTheir manager's instructions.");
        long id = alert();
        await().atMost(Duration.ofSeconds(30)).until(() -> stored(id) != null && !stored(id).get("summary").isNull());

        mvc.perform(get("/api/ai/incidents/" + id + "/summary").with(analyst)).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value(org.hamcrest.Matchers.startsWith(employee + " downloaded")))
                .andExpect(jsonPath("$.alert.riskScore").value(90));
        assertThat(SENT_TO_AI).singleElement().asString().doesNotContain(employee);

        mvc.perform(get("/api/ai/incidents/" + id + "/summary").with(user("neha.auditor", "AUDITOR"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/ai/incidents/999999999/summary").with(analyst)).andExpect(status().isNotFound());
    }

    @Test
    void ifTheAiIsDownWhenAnIncidentOpensTheSummaryIsWrittenLater() throws Exception {
        long id = alert();
        await().atMost(Duration.ofSeconds(30)).until(() -> stored(id) != null && !SENT_TO_AI.isEmpty());
        Thread.sleep(2500); // the retry must be over before we queue an answer
        mvc.perform(get("/api/ai/incidents/" + id + "/summary").with(analyst)).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").doesNotExist()).andExpect(jsonPath("$.alert.employee").value(employee));

        AI_ANSWERS.add("Now it works.");
        mvc.perform(get("/api/ai/incidents/" + id + "/summary").with(analyst)).andExpect(jsonPath("$.summary").value("Now it works."));
    }

    @Test
    void explainsARiskScoreWithTheCallersOwnToken() throws Exception {
        AI_ANSWERS.add("EMPLOYEE_1 has 45 points from one signal.");
        mvc.perform(post("/api/ai/employees/" + employee + "/explain-risk").with(analyst)).andExpect(status().isOk())
                .andExpect(jsonPath("$.explanation").value(employee + " has 45 points from one signal."))
                .andExpect(jsonPath("$.risk.score").value(45));
        assertThat(THREAT_SERVICE_TOKENS).containsExactly("Bearer token");
        assertThat(SENT_TO_AI.getFirst().toString()).doesNotContain(employee);
    }

    @Test
    void tellersAndAnonymousCallersGetNothing() throws Exception {
        ask(user("ravi.teller", "TELLER"), "Who looked at my account?").andExpect(status().isForbidden());
        mvc.perform(get("/api/ai/incidents/1/summary")).andExpect(status().isUnauthorized());
        assertThat(SENT_TO_AI).isEmpty();
    }

    // ------------------------------------------------------------ helpers

    private void activity(String action, String resource, Instant time, Map<String, Object> details) {
        Map<String, Object> all = new LinkedHashMap<>(details);
        all.put("reason", "secret free text");
        UserActivityEvent event = new UserActivityEvent(UUID.randomUUID(), "core-banking-service", time, "cid", "10.0.0.7",
                employee, action, "account", resource, "MUMBAI", "SUCCESS", all);
        kafka.send(KafkaTopics.USER_ACTIVITY, employee, json.writeValueAsString(event));
        kafka.send(KafkaTopics.USER_ACTIVITY, employee, json.writeValueAsString(event)); // twice: must be stored once
    }

    private long alert() {
        long id = UUID.randomUUID().getMostSignificantBits() >>> 1;
        ThreatAlert alert = new ThreatAlert(UUID.randomUUID(), id, Instant.now(), employee, "CRITICAL", 90, true,
                List.of(new ThreatAlert.Reason("MASS_DOWNLOAD", 45, "Viewed 1000 customer records within 10 minutes", Instant.now())));
        kafka.send(KafkaTopics.THREAT_ALERTS, employee, json.writeValueAsString(alert));
        return id;
    }

    private void waitUntilIndexed(long events) {
        await().atMost(Duration.ofSeconds(60)).until(() -> count("actor", employee) == events);
    }

    private long count(String field, String value) {
        return index.call(client -> {
            client.indices().refresh(r -> r.index(SearchIndex.EVENTS));
            return client.count(c -> c.index(SearchIndex.EVENTS).query(q -> q.term(t -> t.field(field).value(value))));
        }).count();
    }

    private JsonNode stored(long incident) {
        return index.call(client -> client.get(g -> g.index(SearchIndex.INCIDENTS).id(Long.toString(incident)), JsonNode.class)).source();
    }

    private ResultActions ask(JwtRequestPostProcessor user, String question) throws Exception {
        return mvc.perform(post("/api/ai/logs/ask").with(user).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("question", question))));
    }

    private static Instant local(String time) {
        return LocalDateTime.parse(time).atZone(IndexedEvent.ZONE).toInstant();
    }

    /** What the AI would answer: every field is there, unused ones are empty. */
    private static String filters(Map<String, Object> set) {
        Map<String, Object> all = new LinkedHashMap<>();
        all.put("answerable", true);
        all.put("interpretation", "How I understood it.");
        List.of("actions", "actors", "resourceIds", "branches").forEach(name -> all.put(name, List.of()));
        all.put("outcome", "ANY");
        all.put("vipOnly", false);
        List.of("from", "to", "dailyFrom", "dailyTo").forEach(name -> all.put(name, ""));
        all.putAll(set);
        return JSON.writeValueAsString(all);
    }

    private static JwtRequestPostProcessor user(String username, String role) {
        return jwt().jwt(token -> token.claim("preferred_username", username))
                .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"), new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static HttpServer startFakes() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/chat/completions", exchange -> {
                SENT_TO_AI.add(JSON.readTree(exchange.getRequestBody().readAllBytes()));
                String answer = AI_ANSWERS.poll();
                respond(exchange, answer == null ? 503 : 200, answer == null
                        ? Map.of("error", Map.of("message", "Overloaded"))
                        : Map.of("choices", List.of(Map.of("finish_reason", "stop",
                                "message", Map.of("role", "assistant", "content", answer, "reasoning", "thinking...")))));
            });
            server.createContext("/api/threats/employees/", exchange -> {
                THREAT_SERVICE_TOKENS.add(exchange.getRequestHeaders().getFirst("Authorization"));
                String name = exchange.getRequestURI().getPath().substring("/api/threats/employees/".length());
                respond(exchange, 200, Map.of("employee", name, "score", 45, "blocked", false, "signals", List.of()));
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = JSON.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
