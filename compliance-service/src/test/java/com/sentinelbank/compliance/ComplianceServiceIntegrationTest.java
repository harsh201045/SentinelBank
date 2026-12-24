package com.sentinelbank.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.keycloak.KeycloakClient;
import com.sentinelbank.common.keycloak.KeycloakExceptions.KeycloakUnavailableException;
import com.sentinelbank.common.keycloak.KeycloakProperties;
import com.sentinelbank.compliance.check.CheckRun;
import com.sentinelbank.compliance.check.ComplianceCheckService;
import com.sentinelbank.compliance.check.ComplianceRules;
import com.sentinelbank.compliance.history.HistoryListener;

import tools.jackson.databind.json.JsonMapper;

/** Against a REAL PostgreSQL and a REAL Keycloak, started from the project's own realm file. */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "sentinelbank.outbox.publisher.enabled=false", // events stay in the outbox, where tests can see them
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.listener.auto-startup=false", // tests hand the events over themselves
        "sentinelbank.compliance.check-cron=-",
        "management.prometheus.metrics.export.enabled=true",
        "sentinelbank.metrics.token=test-metrics-token",
        "sentinelbank.keycloak.client-secret=" + ComplianceServiceIntegrationTest.SECRET
})
class ComplianceServiceIntegrationTest {

    static final String SECRET = "test-only-secret";

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final GenericContainer<?> KEYCLOAK = new GenericContainer<>("quay.io/keycloak/keycloak:26.8.4")
            .withCommand("start-dev", "--import-realm")
            .withEnv(Map.of("KEYCLOAK_GOVERNANCE_SECRET", SECRET, "KEYCLOAK_COMPLIANCE_SECRET", SECRET))
            .withCopyFileToContainer(MountableFile.forHostPath(Path.of("../infra/keycloak/sentinelbank-realm.json")),
                    "/opt/keycloak/data/import/sentinelbank-realm.json")
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/realms/sentinelbank").forPort(8080).withStartupTimeout(Duration.ofMinutes(3)));

    static {
        CompletableFuture.allOf(CompletableFuture.runAsync(POSTGRES::start), CompletableFuture.runAsync(KEYCLOAK::start))
                .join();
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("sentinelbank.keycloak.base-url", ComplianceServiceIntegrationTest::keycloakUrl);
    }

    private static String keycloakUrl() {
        return "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080);
    }

    /** Someone with more power than this service: gives and takes roles directly in Keycloak. */
    private static final KeycloakClient KEYCLOAK_ADMIN = new KeycloakClient(
            new KeycloakProperties(keycloakUrl(), "sentinelbank", "sentinel-governance", SECRET));

    private static final JwtRequestPostProcessor AUDITOR = user("neha.auditor", "AUDITOR");
    private static final JwtRequestPostProcessor ADMIN = user("arjun.admin", "ADMIN");

    @Autowired WebApplicationContext context;
    @Autowired ComplianceCheckService checks;
    @Autowired HistoryListener listener;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @MockitoSpyBean KeycloakClient keycloak;

    MockMvc mvc;

    @BeforeEach
    void clean() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.execute("TRUNCATE employee_activity, role_changes, known_roles, check_runs, violations, outbox");
        jdbc.execute("UPDATE monitoring SET started_at = now()");
        KEYCLOAK_ADMIN.removeRole("anita.loans", "LOAN_APPROVER");
        KEYCLOAK_ADMIN.removeRole("ravi.teller", "LOAN_OFFICER");
    }

    @Test
    void rolesFromBeforeTheFirstCheckAreFineAndTheDemoRealmHasNoViolations() {
        CheckRun run = checks.run("arjun.admin");
        assertThat(run.employeesChecked()).isEqualTo(6); // no service accounts
        assertThat(run.openViolations()).isZero();
        assertThat(events()).singleElement().asString().contains("COMPLIANCE_CHECK_RUN", "arjun.admin");
    }

    @Test
    void roleGivenDirectlyInKeycloakIsFoundReportedOnceAndResolved() throws Exception {
        checks.run("arjun.admin");
        KEYCLOAK_ADMIN.addRole("anita.loans", "LOAN_APPROVER");

        assertThat(checks.run("arjun.admin").newViolations()).isEqualTo(2);
        CheckRun again = checks.run("arjun.admin");
        assertThat(again.newViolations()).isZero();
        assertThat(again.openViolations()).isEqualTo(2);
        mvc.perform(get("/api/compliance/violations?status=OPEN&employee=anita.loans").with(AUDITOR))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.rule == 'SEPARATION_OF_DUTIES')].severity").value("HIGH"))
                .andExpect(jsonPath("$[?(@.rule == 'ROLE_WITHOUT_APPROVAL')].subject").value("LOAN_APPROVER"));
        assertThat(events()).filteredOn(e -> e.contains("\"COMPLIANCE_VIOLATION\"")).hasSize(2)
                .allSatisfy(e -> assertThat(e).contains("anita.loans", "system:compliance"));

        KEYCLOAK_ADMIN.removeRole("anita.loans", "LOAN_APPROVER");
        assertThat(checks.run("arjun.admin").resolved()).isEqualTo(2);
        mvc.perform(get("/api/compliance/violations?status=RESOLVED").with(AUDITOR))
                .andExpect(jsonPath("$.length()").value(2));
        assertThat(events()).filteredOn(e -> e.contains("COMPLIANCE_VIOLATION_RESOLVED")).hasSize(2);
    }

    @Test
    void approvedRoleIsFineUntilItIsRevokedAndGivenBackWithoutApproval() {
        checks.run("arjun.admin");
        KEYCLOAK_ADMIN.addRole("ravi.teller", "LOAN_OFFICER");
        String granted = roleEvent("ROLE_GRANTED", "access-governance-service");
        listener.onEvent(granted);
        assertThat(checks.run("arjun.admin").openViolations()).isZero();

        listener.onEvent(roleEvent("ROLE_REVOKED", "access-governance-service"));
        listener.onEvent(granted); // delivered twice: must not count as a new approval
        assertThat(checks.run("arjun.admin").openViolations()).isEqualTo(1);
    }

    @Test
    void removedAndReturnedRoleNeedsANewApproval() {
        KEYCLOAK_ADMIN.addRole("ravi.teller", "LOAN_OFFICER");
        checks.run("arjun.admin"); // first check: treated as approved
        KEYCLOAK_ADMIN.removeRole("ravi.teller", "LOAN_OFFICER");
        assertThat(checks.run("arjun.admin").openViolations()).isZero();
        KEYCLOAK_ADMIN.addRole("ravi.teller", "LOAN_OFFICER");
        assertThat(checks.run("arjun.admin").openViolations()).isEqualTo(1);
    }

    @Test
    void onlyAccessGovernanceCanApproveARole() {
        checks.run("arjun.admin");
        KEYCLOAK_ADMIN.addRole("ravi.teller", "LOAN_OFFICER");
        listener.onEvent(roleEvent("ROLE_GRANTED", "core-banking-service"));
        assertThat(checks.run("arjun.admin").openViolations()).isEqualTo(1);
    }

    @Test
    void whenKeycloakFailsHalfwayNothingChanges() throws Exception {
        checks.run("arjun.admin");
        KEYCLOAK_ADMIN.addRole("anita.loans", "LOAN_APPROVER");
        checks.run("arjun.admin");
        doThrow(new KeycloakUnavailableException(null)).when(keycloak).employeesWithRole("ADMIN");

        mvc.perform(post("/api/compliance/checks").with(ADMIN)).andExpect(status().isServiceUnavailable());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM violations WHERE resolved_at IS NULL", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM check_runs", Integer.class)).isEqualTo(2);
    }

    @Test
    void serviceAccountCantChangeRoles() {
        assertThat(keycloak.rolesOf("ravi.teller")).contains("TELLER");
        assertThatThrownBy(() -> keycloak.addRole("ravi.teller", "ADMIN")).isInstanceOf(KeycloakUnavailableException.class);
        assertThat(keycloak.rolesOf("ravi.teller")).doesNotContain("ADMIN");
    }

    @Test
    void reportIsAPdfWithEverythingAndItsHashIsRecorded() throws Exception {
        checks.run("arjun.admin");
        KEYCLOAK_ADMIN.addRole("anita.loans", "LOAN_APPROVER");
        checks.run("arjun.admin");
        listener.onEvent(roleEvent("ROLE_GRANTED", "access-governance-service"));
        LocalDate today = LocalDate.now(ComplianceRules.ZONE);

        MockHttpServletResponse response = mvc.perform(get("/api/compliance/report").with(AUDITOR)
                        .param("from", today.minusDays(6).toString()).param("to", today.toString()))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        Files.write(Path.of("target/report.pdf"), response.getContentAsByteArray()); // to look at

        PdfReader pdf = new PdfReader(response.getContentAsByteArray());
        StringBuilder text = new StringBuilder();
        for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
            text.append(new PdfTextExtractor(pdf).getTextFromPage(page)).append(' ');
        }
        assertThat(text.toString().replaceAll("\\s+", " ")).contains("Compliance Report", "neha.auditor", "1 of 7",
                "anita.loans", "Has both LOAN_APPROVER and LOAN_OFFICER", "ravi.teller", "Granted", "priya.manager");
        assertThat(events()).last().asString().contains("COMPLIANCE_REPORT_DOWNLOADED", "neha.auditor",
                response.getHeader("X-Report-SHA256"));
    }

    @Test
    void invalidPeriodsAreRefused() throws Exception {
        for (String query : List.of("from=2026-02-01&to=2026-01-01", "from=2020-01-01&to=2026-01-01",
                "from=2999-01-01&to=2999-01-02", "from=yesterday&to=2026-01-01", "to=2026-01-01")) {
            mvc.perform(get("/api/compliance/report?" + query).with(AUDITOR)).andExpect(status().isBadRequest());
        }
        assertThat(events()).isEmpty();
    }

    @Test
    void onlyAuditorsAndAdminsMayReadAndOnlyAdminsMayStartACheck() throws Exception {
        mvc.perform(get("/api/compliance/violations")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/compliance/violations").with(user("ravi.teller", "TELLER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/compliance/checks").with(AUDITOR)).andExpect(status().isForbidden());
        assertThat(events()).hasSize(2).allSatisfy(e -> assertThat(e).contains("ACCESS_DENIED"));
        mvc.perform(post("/api/compliance/checks").with(ADMIN)).andExpect(status().isCreated());
        mvc.perform(get("/api/compliance/checks").with(AUDITOR)).andExpect(jsonPath("$[0].startedBy").value("arjun.admin"));
    }

    @Test
    void metricsNeedTheirOwnToken() throws Exception {
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer wrong")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").with(ADMIN)).andExpect(status().is4xxClientError());
        String metrics = mvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer test-metrics-token"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(metrics).contains("sentinelbank_compliance_last_check_seconds", "sentinelbank_compliance_violations_open");
    }

    // ------------------------------------------------------------ helpers

    private String roleEvent(String action, String source) {
        return json.writeValueAsString(new UserActivityEvent(UUID.randomUUID(), source, Instant.now(), "cid", null,
                "system:access-governance", action, "employee", "ravi.teller", null, "SUCCESS",
                Map.of("role", "LOAN_OFFICER", "decidedBy", "priya.manager")));
    }

    private List<String> events() {
        return jdbc.queryForList("SELECT payload FROM outbox ORDER BY id", String.class);
    }

    private static JwtRequestPostProcessor user(String username, String role) {
        return jwt().jwt(token -> token.claim("preferred_username", username))
                .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"), new SimpleGrantedAuthority("ROLE_" + role));
    }
}
