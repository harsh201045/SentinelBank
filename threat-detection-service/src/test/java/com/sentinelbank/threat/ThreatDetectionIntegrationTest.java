package com.sentinelbank.threat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.security.Blocklist;
import com.sentinelbank.threat.blocklist.BlocklistService;
import com.sentinelbank.threat.detection.RiskScores;
import com.sentinelbank.threat.detection.RiskSignal;
import com.sentinelbank.threat.detection.ThreatDetector;

import tools.jackson.databind.json.JsonMapper;

/** The whole service against a REAL PostgreSQL, Kafka and Redis. */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        // The timer is off: tests look at the events waiting in the outbox
        "sentinelbank.outbox.publisher.enabled=false",
        "sentinelbank.threats.blocklist-sync-interval=1h",
        "spring.data.redis.password="
})
class ThreatDetectionIntegrationTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final String RAVI = "ravi.teller";

    static {
        CompletableFuture.allOf(CompletableFuture.runAsync(POSTGRES::start), CompletableFuture.runAsync(KAFKA::start),
                CompletableFuture.runAsync(REDIS::start)).join();
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        // Always open, so the tests behave the same day and night. Odd hours have their own test: RuleEngineTest.
        registry.add("sentinelbank.threats.office-opens", () -> "00:00");
        registry.add("sentinelbank.threats.office-closes", () -> "23:59:59.999999999");
    }

    @Autowired WebApplicationContext context;
    @Autowired ThreatDetector detector;
    @Autowired RiskScores scores;
    @Autowired BlocklistService blocklist;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired KafkaTemplate<Object, Object> kafka;
    @Autowired JsonMapper json;

    MockMvc mvc;

    @BeforeEach
    void clean() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.execute("TRUNCATE activity_observations, risk_signals, incidents, risk_resets, blocked_users, outbox");
        redis.delete(Blocklist.REDIS_KEY);
    }

    // ------------------------------------------------------------ rules and score

    @Test
    void normalWorkHasNoRisk() {
        for (int i = 0; i < 20; i++) {
            detect(view("C10" + i, false));
        }
        assertThat(scores.of(RAVI).score()).isZero();
        assertThat(waitingFor(KafkaTopics.THREAT_ALERTS)).isEmpty();
    }

    @Test
    void massDownloadBlocksTheEmployeeOpensAnIncidentAndSendsAnAlert() {
        for (int page = 0; page < 20; page++) {
            detect(list(50));
        }

        assertThat(rules()).containsExactly("BULK_ACCESS", "MASS_DOWNLOAD"); // once each, not once per page
        assertThat(scores.of(RAVI).score()).isEqualTo(90);
        assertThat(blockedInRedis(RAVI)).isTrue();
        assertThat(jdbc.queryForMap("SELECT status, severity, peak_score FROM incidents"))
                .containsEntry("status", "OPEN").containsEntry("severity", "CRITICAL").containsEntry("peak_score", 90);
        assertThat(waitingFor(KafkaTopics.THREAT_ALERTS)).singleElement().asString()
                .contains("\"employeeBlocked\":true", "\"riskScore\":90", "mass download");
        assertThat(waitingFor(KafkaTopics.USER_ACTIVITY)).singleElement().asString()
                .contains("USER_BLOCKED", "system:threat-detection", RAVI);
    }

    @Test
    void anIncidentOpensFirstAndBecomesCriticalLater() {
        detect(event("SEPARATION_OF_DUTIES_VIOLATION", "DENIED", Map.of()));
        assertThat(scores.of(RAVI).score()).isEqualTo(40);
        assertThat(count("incidents")).isZero();

        detect(event("RATE_LIMITED", "DENIED", Map.of()));
        assertThat(jdbc.queryForObject("SELECT severity FROM incidents", String.class)).isEqualTo("HIGH");
        assertThat(blockedInRedis(RAVI)).isFalse();

        for (int i = 0; i < 5; i++) {
            detect(event("ACCESS_DENIED", "DENIED", Map.of()));
        }
        assertThat(count("incidents")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT severity FROM incidents", String.class)).isEqualTo("CRITICAL");
        assertThat(blockedInRedis(RAVI)).isTrue();
        assertThat(waitingFor(KafkaTopics.THREAT_ALERTS)).hasSize(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM risk_signals WHERE incident_id IS NOT NULL",
                Integer.class)).isEqualTo(3);
    }

    @Test
    void lookingAtSeveralVipCustomersIsSuspiciousButNotTheSameOneAgain() {
        for (int i = 0; i < 5; i++) {
            detect(view("C1003", true));
        }
        assertThat(rules()).isEmpty();
        detect(view("C1007", true));
        detect(view("C1009", true));
        assertThat(rules()).containsExactly("VIP_SNOOPING");
    }

    @Test
    void repeatedPiiRevealsAreSuspicious() {
        for (int i = 0; i < 5; i++) {
            detect(event("REVEAL_PII", "SUCCESS", Map.of("vip", false)));
        }
        assertThat(rules()).containsExactly("PII_REVEAL_SPIKE");
    }

    @Test
    void aDuplicateEventCountsOnce() {
        String message = message(list(150));
        detector.onEvent(message);
        detector.onEvent(message);
        assertThat(rules()).isEmpty(); // 150 records, not 300
    }

    @Test
    void theScoreFadesWithTime() {
        Instant fourHoursAgo = Instant.now().minus(Duration.ofHours(4));
        detect(event("SEPARATION_OF_DUTIES_VIOLATION", "DENIED", "10.2.3.4", fourHoursAgo, Map.of()));
        assertThat(scores.of(RAVI).score()).isEqualTo(20); // 40 points, one half-life ago
    }

    @Test
    void veryOldEventsNeverBlockAnyone() {
        Instant lastWeek = Instant.now().minus(Duration.ofDays(7));
        detect(event("LIST_CUSTOMERS", "SUCCESS", "10.2.3.4", lastWeek, Map.of("recordCount", 5000)));
        assertThat(rules()).isEmpty();
        assertThat(blocklist.isBlocked(RAVI)).isFalse();
    }

    @Test
    void baselineNoticesUnusualVolumeAndANewIpAddress() {
        sixQuietDays();
        detect(list(30));
        assertThat(rules()).isEmpty();

        detect(list(40)); // 70 today, 10 on a usual day
        detect(event("VIEW_ACCOUNT", "SUCCESS", "203.0.113.9", Instant.now(), Map.of()));
        assertThat(rules()).containsExactly("UNUSUAL_VOLUME", "NEW_IP_ADDRESS");
    }

    @Test
    void newEmployeesHaveNoBaselineYet() {
        detect(list(70));
        detect(event("VIEW_ACCOUNT", "SUCCESS", "203.0.113.9", Instant.now(), Map.of()));
        assertThat(rules()).isEmpty();
    }

    // ------------------------------------------------------------ analysts

    @Test
    void falsePositiveUnblocksAndTheSameActivityDoesNotCountAgain() throws Exception {
        long id = massDownload();
        resolve(id, "sam.analyst", "FALSE_POSITIVE").andExpect(status().isOk())
                .andExpect(jsonPath("$.incident.status").value("RESOLVED"))
                .andExpect(jsonPath("$.employeeBlocked").value(false))
                .andExpect(jsonPath("$.signals.length()").value(2));

        assertThat(blockedInRedis(RAVI)).isFalse();
        detect(view("C1001", false)); // still within 10 minutes of the download
        assertThat(scores.of(RAVI).score()).isZero();
        assertThat(blocklist.isBlocked(RAVI)).isFalse();

        resolve(id, "sam.analyst", "FALSE_POSITIVE").andExpect(status().isConflict());
    }

    @Test
    void confirmedThreatStaysBlockedUntilSomeoneUnblocks() throws Exception {
        long id = massDownload();
        act("/employees/" + RAVI + "/unblock", "sam.analyst", "{\"reason\":\"trying to skip the incident\"}")
                .andExpect(status().isConflict());

        resolve(id, "sam.analyst", "CONFIRMED_THREAT").andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeBlocked").value(true));
        assertThat(blockedInRedis(RAVI)).isTrue();

        act("/employees/" + RAVI + "/unblock", "arjun.admin", "{\"reason\":\"HR process finished, access restored\"}")
                .andExpect(status().isNoContent());
        assertThat(blockedInRedis(RAVI)).isFalse();
        assertThat(waitingFor(KafkaTopics.USER_ACTIVITY)).anySatisfy(e ->
                assertThat(e).contains("USER_UNBLOCKED", "arjun.admin", "HR process finished"));
    }

    @Test
    void nobodyDecidesAboutThemselves() throws Exception {
        for (int page = 0; page < 20; page++) {
            detect(new UserActivityEvent(UUID.randomUUID(), "test", Instant.now(), null, "10.2.3.4", "sam.analyst",
                    "LIST_CUSTOMERS", "customer", "*", null, "SUCCESS", Map.of("recordCount", 50)));
        }
        long id = jdbc.queryForObject("SELECT id FROM incidents", Long.class);
        resolve(id, "sam.analyst", "FALSE_POSITIVE").andExpect(status().isForbidden());
        act("/employees/sam.analyst/unblock", "sam.analyst", "{\"reason\":\"it was not me, promise\"}")
                .andExpect(status().isForbidden());

        assertThat(blocklist.isBlocked("sam.analyst")).isTrue();
        assertThat(waitingFor(KafkaTopics.USER_ACTIVITY)).filteredOn(e -> e.contains("OWN_CASE")).hasSize(2);
    }

    @Test
    void apiChecksRolesAndInput() throws Exception {
        mvc.perform(get("/api/threats/incidents")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/threats/incidents").with(user(RAVI, "TELLER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/threats/incidents").with(user("neha.auditor", "AUDITOR"))).andExpect(status().isForbidden());

        for (String url : List.of("/incidents?status=NOPE", "/incidents?size=101", "/incidents/abc", "/employees/A%20B")) {
            mvc.perform(get("/api/threats" + url.replace("%20", " ")).with(user("sam.analyst", "SECURITY_ANALYST")))
                    .andExpect(status().isBadRequest());
        }
        act("/employees/x/block", "sam.analyst", "{\"reason\":\"short\"}").andExpect(status().isBadRequest());
        act("/employees/x/block", "sam.analyst", "not json").andExpect(status().isBadRequest());
        mvc.perform(get("/api/threats/incidents/999").with(user("sam.analyst", "SECURITY_ANALYST")))
                .andExpect(status().isNotFound());
    }

    @Test
    void analystSeesWhoIsRiskyAndWhy() throws Exception {
        massDownload();
        mvc.perform(get("/api/threats/employees").with(user("sam.analyst", "SECURITY_ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].employee").value(RAVI))
                .andExpect(jsonPath("$[0].score").value(90))
                .andExpect(jsonPath("$[0].blocked").value(true))
                .andExpect(jsonPath("$[0].signals[0].description").value("Viewed 200 customer records within 10 minutes"));
        mvc.perform(get("/api/threats/incidents?status=OPEN&employee=" + RAVI).with(user("sam.analyst", "SECURITY_ANALYST")))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    // ------------------------------------------------------------ Redis and Kafka

    @Test
    void syncRestoresTheBlocklistAfterRedisLostItAndRemovesStrangers() {
        massDownload();
        redis.delete(Blocklist.REDIS_KEY);
        redis.opsForSet().add(Blocklist.REDIS_KEY, "someone.else");

        blocklist.syncRedis();

        assertThat(redis.opsForSet().members(Blocklist.REDIS_KEY)).containsExactly(RAVI);
    }

    @Test
    void eventsArriveThroughKafkaAndABrokenOneBlocksNothing() {
        kafka.send(KafkaTopics.USER_ACTIVITY, RAVI, "this is not JSON");
        kafka.send(KafkaTopics.USER_ACTIVITY, RAVI, message(event("SEPARATION_OF_DUTIES_VIOLATION", "DENIED", Map.of())));
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(rules()).containsExactly("SEPARATION_OF_DUTIES"));
    }

    // ------------------------------------------------------------ helpers

    private long massDownload() {
        for (int page = 0; page < 20; page++) {
            detect(list(50));
        }
        return jdbc.queryForObject("SELECT id FROM incidents", Long.class);
    }

    private void sixQuietDays() {
        ZonedDateTime noon = ZonedDateTime.now(INDIA).with(LocalTime.NOON);
        for (int day = 1; day <= 6; day++) {
            detect(event("LIST_CUSTOMERS", "SUCCESS", "10.2.3.4", noon.minusDays(day + 1).toInstant(),
                    Map.of("recordCount", 10)));
        }
    }

    private void detect(UserActivityEvent event) {
        detector.onEvent(message(event));
    }

    private String message(UserActivityEvent event) {
        return json.writeValueAsString(event);
    }

    private static UserActivityEvent list(int records) {
        return event("LIST_CUSTOMERS", "SUCCESS", Map.of("recordCount", records, "page", 0));
    }

    private static UserActivityEvent view(String customer, boolean vip) {
        return new UserActivityEvent(UUID.randomUUID(), "test", Instant.now(), "test-0001", "10.2.3.4", RAVI,
                "VIEW_CUSTOMER", "customer", customer, "MUMBAI", "SUCCESS", Map.of("vip", vip));
    }

    private static UserActivityEvent event(String action, String outcome, Map<String, Object> details) {
        return event(action, outcome, "10.2.3.4", Instant.now(), details);
    }

    private static UserActivityEvent event(String action, String outcome, String ip, Instant time,
                                           Map<String, Object> details) {
        return new UserActivityEvent(UUID.randomUUID(), "test", time, "test-0001", ip, RAVI, action, "customer", "*",
                "MUMBAI", outcome, details);
    }

    private List<String> rules() {
        return scores.of(RAVI).signals().stream().map(RiskSignal::rule).toList();
    }

    private boolean blockedInRedis(String user) {
        return Boolean.TRUE.equals(redis.opsForSet().isMember(Blocklist.REDIS_KEY, user));
    }

    private List<String> waitingFor(String topic) {
        return jdbc.queryForList("SELECT payload FROM outbox WHERE topic = ? ORDER BY id", String.class, topic);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private ResultActions resolve(long id, String analyst, String verdict) throws Exception {
        return act("/incidents/" + id + "/resolve", analyst,
                "{\"verdict\":\"%s\",\"note\":\"Checked with the branch manager\"}".formatted(verdict));
    }

    private ResultActions act(String url, String analyst, String body) throws Exception {
        return mvc.perform(post("/api/threats" + url).with(user(analyst, "SECURITY_ANALYST"))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static JwtRequestPostProcessor user(String username, String role) {
        return jwt().jwt(token -> token.claim("preferred_username", username))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
