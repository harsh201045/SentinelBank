package com.sentinelbank.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.sentinelbank.audit.chain.AuditTrail;
import com.sentinelbank.audit.chain.ChainVerifier;
import com.sentinelbank.audit.chain.ChainVerifier.ChainReport;
import com.sentinelbank.audit.chain.ChainVerifier.Checkpoint;
import com.sentinelbank.audit.chain.ChainVerifier.Problem;
import com.sentinelbank.audit.config.KafkaConfig;
import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.web.CorrelationIdMdcFilter;

import tools.jackson.databind.json.JsonMapper;

/** The whole audit service against a REAL Kafka and a REAL PostgreSQL. */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "sentinelbank.audit.chain-key=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="
})
class AuditServiceIntegrationTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");

    static {
        CompletableFuture.allOf(CompletableFuture.runAsync(POSTGRES::start), CompletableFuture.runAsync(KAFKA::start))
                .join();
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired WebApplicationContext context;
    @Autowired AuditTrail auditTrail;
    @Autowired ChainVerifier verifier;
    @Autowired JdbcTemplate jdbc;
    @Autowired KafkaTemplate<Object, Object> kafka;
    @Autowired JsonMapper json;

    MockMvc mvc;

    @BeforeEach
    void emptyLog() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(new CorrelationIdMdcFilter()).apply(springSecurity()).build();
        asAttacker("TRUNCATE audit_entries");
        jdbc.update("UPDATE audit_chain_head SET sequence = 0, hash = repeat('0', 64)");
    }

    // ------------------------------------------------------------ from Kafka into the chain

    @Test
    void storesEventsFromKafkaAsAValidChain() {
        for (int i = 0; i < 5; i++) {
            send(event("ravi.teller", "VIEW_CUSTOMER", Map.of("vip", true)));
        }
        awaitEntries(5);

        ChainReport report = verifier.verify(null);
        assertThat(report.valid()).isTrue();
        assertThat(report.entriesChecked()).isEqualTo(5);
    }

    @Test
    void anEventDeliveredTwiceIsStoredOnce() {
        UserActivityEvent event = event("ravi.teller", "VIEW_CUSTOMER", Map.of());
        send(event);
        send(event);
        send(event("ravi.teller", "VIEW_ACCOUNT", Map.of())); // same key, so processed after both copies
        awaitAction("VIEW_ACCOUNT");

        assertThat(count()).isEqualTo(2);
    }

    @Test
    void moneyAmountsStayExact() {
        send(event("ravi.teller", "TRANSFER_COMPLETED", Map.of("amount", new BigDecimal("12345678901234567.10"))));
        awaitEntries(1);

        assertThat(jdbc.queryForObject("SELECT details FROM audit_entries", String.class))
                .isEqualTo("{\"amount\":12345678901234567.10}");
    }

    @Test
    void unusableMessagesGoToTheDeadLetterTopicAndDontBlockOthers() {
        kafka.send(KafkaTopics.USER_ACTIVITY, "ravi.teller", "this is not JSON");
        kafka.send(KafkaTopics.USER_ACTIVITY, "ravi.teller", "{\"actor\":\"no-event-id\"}");
        send(event("ravi.teller", "VIEW_CUSTOMER", Map.of()));
        awaitEntries(1);

        assertThat(deadLetters()).contains("this is not JSON", "{\"actor\":\"no-event-id\"}");
    }

    @Test
    void simultaneousAppendsStillFormOneValidChain() {
        CompletableFuture.allOf(IntStream.range(0, 100)
                .mapToObj(i -> CompletableFuture.runAsync(() ->
                        auditTrail.append(event("user" + i, "VIEW_CUSTOMER", Map.of()))))
                .toArray(CompletableFuture[]::new)).join();

        ChainReport report = verifier.verify(null);
        assertThat(report.valid()).isTrue();
        assertThat(report.entriesChecked()).isEqualTo(100);
    }

    // ------------------------------------------------------------ tampering

    @Test
    void databaseRefusesToChangeOrDeleteEntries() {
        append(1);
        for (String sql : List.of("UPDATE audit_entries SET actor = 'x'", "DELETE FROM audit_entries",
                "TRUNCATE audit_entries")) {
            assertThatThrownBy(() -> jdbc.execute(sql)).hasStackTraceContaining("append-only");
        }
    }

    @Test
    void detectsAnEditedEntry() {
        append(5);
        asAttacker("UPDATE audit_entries SET actor = 'someone.else' WHERE sequence = 3");
        assertBroken(Problem.ENTRY_MODIFIED, 3);
    }

    @Test
    void detectsADeletedEntry() {
        append(5);
        asAttacker("DELETE FROM audit_entries WHERE sequence = 3");
        assertBroken(Problem.ENTRY_MISSING, 3);
    }

    @Test
    void detectsADeletedLastEntry() {
        append(5);
        asAttacker("DELETE FROM audit_entries WHERE sequence = 5");
        assertBroken(Problem.HEAD_MISMATCH, 5);
    }

    @Test
    void checkpointDetectsEntriesCutOffTheEndWithTheHeadMovedBack() {
        append(5);
        ChainReport before = verifier.verify(null);
        Checkpoint checkpoint = new Checkpoint(before.headSequence(), before.headHash());

        asAttacker("DELETE FROM audit_entries WHERE sequence > 3");
        jdbc.update("""
                UPDATE audit_chain_head SET sequence = 3,
                    hash = (SELECT hash FROM audit_entries WHERE sequence = 3)""");

        assertThat(verifier.verify(null).valid()).isTrue(); // the chain alone can't show this...
        assertThat(verifier.verify(checkpoint).problem()).isEqualTo(Problem.CHECKPOINT_MISMATCH); // ...this can

        append(5); // and new entries growing past the checkpoint don't hide it
        assertThat(verifier.verify(checkpoint).problem()).isEqualTo(Problem.CHECKPOINT_MISMATCH);
    }

    // ------------------------------------------------------------ API

    @Test
    void auditorSearchesTheLogAndTheSearchItselfIsAudited() throws Exception {
        auditTrail.append(event("ravi.teller", "VIEW_CUSTOMER", Map.of("vip", true)));
        auditTrail.append(event("anita.loans", "VIEW_CUSTOMER", Map.of("vip", false)));

        mvc.perform(get("/api/audit/logs?actor=ravi.teller&from=2020-01-01T00:00:00Z").with(user("neha.auditor", "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].actor").value("ravi.teller"))
                .andExpect(jsonPath("$.content[0].details.vip").value(true));

        mvc.perform(get("/api/audit/logs?actor=neha.auditor").with(user("sam.analyst", "SECURITY_ANALYST")))
                .andExpect(jsonPath("$.content[0].action").value("SEARCH_AUDIT_LOG"))
                .andExpect(jsonPath("$.content[0].details.actor").value("ravi.teller"));
        assertThat(verifier.verify(null).valid()).isTrue();
    }

    @Test
    void verifyReportsTampering() throws Exception {
        append(3);
        mvc.perform(get("/api/audit/verify").with(user("neha.auditor", "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.entriesChecked").value(3));

        asAttacker("UPDATE audit_entries SET outcome = 'DENIED' WHERE sequence = 2");
        mvc.perform(get("/api/audit/verify").with(user("neha.auditor", "AUDITOR")))
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.problem").value("ENTRY_MODIFIED"))
                .andExpect(jsonPath("$.brokenAtSequence").value(2));
    }

    @Test
    void wrongRolesAreRejectedAndRecorded() throws Exception {
        mvc.perform(get("/api/audit/logs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/audit/logs").with(user("ravi.teller", "TELLER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/audit/verify").with(user("sam.analyst", "SECURITY_ANALYST")))
                .andExpect(status().isForbidden());

        assertThat(jdbc.queryForList("SELECT actor FROM audit_entries WHERE action = 'ACCESS_DENIED' ORDER BY sequence",
                String.class)).containsExactly("ravi.teller", "sam.analyst");
    }

    @Test
    void badInputGetsA400AndUnknownEntriesA404() throws Exception {
        for (String url : List.of("/logs?size=101", "/logs?page=-1", "/logs?from=yesterday", "/logs/abc",
                "/verify?checkpointSequence=5", "/verify?checkpointSequence=5&checkpointHash=zz")) {
            mvc.perform(get("/api/audit" + url).with(user("neha.auditor", "AUDITOR")))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/audit/logs/999").with(user("neha.auditor", "AUDITOR"))).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ helpers

    /** What someone with full database access could do: switch the append-only trigger off first. */
    private void asAttacker(String sql) {
        jdbc.execute("ALTER TABLE audit_entries DISABLE TRIGGER audit_entries_append_only");
        jdbc.execute(sql);
        jdbc.execute("ALTER TABLE audit_entries ENABLE TRIGGER audit_entries_append_only");
    }

    private void assertBroken(Problem problem, long sequence) {
        ChainReport report = verifier.verify(null);
        assertThat(report.valid()).isFalse();
        assertThat(report.problem()).isEqualTo(problem);
        assertThat(report.brokenAtSequence()).isEqualTo(sequence);
    }

    private void append(int events) {
        for (int i = 0; i < events; i++) {
            auditTrail.append(event("ravi.teller", "VIEW_CUSTOMER", Map.of("i", i)));
        }
    }

    private void send(UserActivityEvent event) {
        kafka.send(KafkaTopics.USER_ACTIVITY, event.actor(), json.writeValueAsString(event));
    }

    private void awaitEntries(int expected) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(count()).isEqualTo(expected));
    }

    private void awaitAction(String action) {
        await().atMost(Duration.ofSeconds(30)).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM audit_entries WHERE action = ?", Integer.class, action) == 1);
    }

    private int count() {
        return jdbc.queryForObject("SELECT count(*) FROM audit_entries", Integer.class);
    }

    private static List<String> deadLetters() {
        try (var consumer = new KafkaConsumer<>(Map.<String, Object>of(
                "bootstrap.servers", KAFKA.getBootstrapServers(), "group.id", "dead-letter-test",
                "auto.offset.reset", "earliest"), new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(KafkaConfig.DEAD_LETTER_TOPIC));
            List<String> values = new java.util.ArrayList<>();
            for (int i = 0; i < 20 && values.size() < 2; i++) {
                consumer.poll(Duration.ofSeconds(1)).forEach(message -> values.add(message.value()));
            }
            return values;
        }
    }

    private static UserActivityEvent event(String actor, String action, Map<String, Object> details) {
        return new UserActivityEvent(UUID.randomUUID(), "test", Instant.now(), "test-0001", "10.2.3.4", actor, action,
                "customer", "C1001", "MUMBAI", "SUCCESS", details);
    }

    private static JwtRequestPostProcessor user(String username, String role) {
        return jwt().jwt(token -> token.claim("preferred_username", username))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
