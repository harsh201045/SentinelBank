package com.sentinelbank.banking.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;
import com.sentinelbank.banking.security.CurrentEmployee;
import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.messaging.OutboxPublisher;
import com.sentinelbank.common.web.CorrelationIdMdcFilter;

import tools.jackson.databind.json.JsonMapper;

/** Activity events: saved with the banking change, then delivered to a REAL Kafka. */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        // The timer is off so that each test decides when publishing happens
        "sentinelbank.outbox.publisher.enabled=false",
        "sentinelbank.pii.encryption-key=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
        "sentinelbank.pii.hmac-key=ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8="
})
class OutboxTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");
    private static final CurrentEmployee RAVI = new CurrentEmployee("ravi.teller", Set.of("TELLER"), Set.of("MUMBAI"));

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
    @Autowired ActivityRecorder recorder;
    @Autowired JdbcTemplate jdbc;
    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JsonMapper json;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(new CorrelationIdMdcFilter()).apply(springSecurity()).build();
        jdbc.update("DELETE FROM outbox");
    }

    @Test
    void viewingACustomerReachesKafkaAndEmptiesTheOutbox() throws Exception {
        mvc.perform(get("/api/banking/customers/C1003").with(employee("ravi.teller", "TELLER"))
                        .header("X-Correlation-Id", "outbox-test-0001").header("X-Client-Ip", "10.2.3.4"))
                .andExpect(status().isOk());
        assertThat(waiting()).isEqualTo(1);

        new OutboxPublisher(jdbc, kafka, transactionManager).publishWaitingEvents();

        assertThat(waiting()).isZero();
        ConsumerRecord<String, String> message = findInTopic("outbox-test-0001");
        assertThat(message.key()).isEqualTo("ravi.teller");
        UserActivityEvent event = json.readValue(message.value(), UserActivityEvent.class);
        assertThat(event.eventId()).isNotNull();
        assertThat(event.action()).isEqualTo("VIEW_CUSTOMER");
        assertThat(event.resourceId()).isEqualTo("C1003");
        assertThat(event.clientIp()).isEqualTo("10.2.3.4");
        assertThat(event.outcome()).isEqualTo("SUCCESS");
        assertThat(event.details()).containsEntry("vip", true);
    }

    @Test
    void eventsStayInTheOutboxWhileKafkaIsDown() {
        recorder.success(RAVI, ActivityAction.VIEW_ACCOUNT, "account", "SB10010001", "MUMBAI", Map.of());
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> brokenKafka = mock(KafkaTemplate.class);
        when(brokenKafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        new OutboxPublisher(jdbc, brokenKafka, transactionManager).publishWaitingEvents();
        assertThat(waiting()).isEqualTo(1);

        new OutboxPublisher(jdbc, kafka, transactionManager).publishWaitingEvents();
        assertThat(waiting()).isZero();
    }

    @Test
    void noEventWhenTheBankingChangeIsRolledBack() {
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            recorder.success(RAVI, ActivityAction.TRANSFER_COMPLETED, "transfer", "TRF-x", "MUMBAI", Map.of());
            tx.setRollbackOnly();
        });
        assertThat(waiting()).isZero();
    }

    @Test
    void approvingYourOwnTransferLeavesEvidenceEvenThoughItIsRolledBack() throws Exception {
        String response = mvc.perform(post("/api/banking/transfers").with(employee("priya.manager", "BRANCH_MANAGER"))
                        .header("Idempotency-Key", "outbox-test-sod-1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromAccount\":\"SB10010002\",\"toAccount\":\"SB10020001\",\"amount\":250000.00}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String reference = JsonPath.read(response, "$.reference");
        jdbc.update("DELETE FROM outbox");

        mvc.perform(post("/api/banking/transfers/" + reference + "/approve")
                .with(employee("priya.manager", "BRANCH_MANAGER"))).andExpect(status().isForbidden());

        assertThat(jdbc.queryForList("SELECT payload FROM outbox", String.class))
                .singleElement().asString().contains("SEPARATION_OF_DUTIES_VIOLATION", reference, "250000.00");
    }

    @Test
    void callingTheServiceDirectlyWithTheWrongRoleIsRecorded() throws Exception {
        mvc.perform(get("/api/banking/customers").with(employee("neha.auditor", "AUDITOR")))
                .andExpect(status().isForbidden());

        assertThat(jdbc.queryForList("SELECT payload FROM outbox", String.class))
                .singleElement().asString().contains("ACCESS_DENIED", "neha.auditor", "MISSING_ROLE");
    }

    private int waiting() {
        return jdbc.queryForObject("SELECT count(*) FROM outbox", Integer.class);
    }

    private static ConsumerRecord<String, String> findInTopic(String text) {
        try (var consumer = new KafkaConsumer<>(Map.<String, Object>of(
                "bootstrap.servers", KAFKA.getBootstrapServers(), "group.id", "outbox-test",
                "auto.offset.reset", "earliest"), new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(KafkaTopics.USER_ACTIVITY));
            for (int i = 0; i < 20; i++) {
                for (ConsumerRecord<String, String> message : consumer.poll(Duration.ofSeconds(1))) {
                    if (message.value().contains(text)) {
                        return message;
                    }
                }
            }
            throw new AssertionError("No message containing " + text);
        }
    }

    private static JwtRequestPostProcessor employee(String username, String role) {
        return jwt().jwt(token -> token.claim("preferred_username", username).claim("branches", List.of("MUMBAI")))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
