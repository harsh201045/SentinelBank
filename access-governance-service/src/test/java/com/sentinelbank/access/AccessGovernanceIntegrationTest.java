package com.sentinelbank.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

import com.jayway.jsonpath.JsonPath;
import com.sentinelbank.access.change.RoleChangeService;
import com.sentinelbank.common.keycloak.KeycloakClient;
import com.sentinelbank.common.security.Roles;
import com.sentinelbank.common.keycloak.KeycloakExceptions.KeycloakUnavailableException;

/**
 * Against a REAL PostgreSQL and a REAL Keycloak, started from the project's own realm file.
 * So this also proves that the service account in that file has the permissions it needs.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "sentinelbank.outbox.publisher.enabled=false", // events stay in the outbox, where tests can see them
        "spring.kafka.admin.auto-create=false",
        "sentinelbank.governance.role-change-interval=1h", // tests decide when to retry
        "sentinelbank.governance.review-cron=-",
        "sentinelbank.keycloak.client-secret=" + AccessGovernanceIntegrationTest.SECRET
})
class AccessGovernanceIntegrationTest {

    static final String SECRET = "test-only-secret";

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final GenericContainer<?> KEYCLOAK = new GenericContainer<>("quay.io/keycloak/keycloak:26.8.4")
            .withCommand("start-dev", "--import-realm")
            .withEnv("KEYCLOAK_GOVERNANCE_SECRET", SECRET)
            .withEnv("KEYCLOAK_COMPLIANCE_SECRET", SECRET)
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
        registry.add("sentinelbank.keycloak.base-url",
                () -> "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080));
    }

    private static final JwtRequestPostProcessor RAVI = user("ravi.teller", "MUMBAI", "TELLER");
    private static final JwtRequestPostProcessor ANITA = user("anita.loans", "PUNE", "LOAN_OFFICER");
    private static final JwtRequestPostProcessor PRIYA = user("priya.manager", "MUMBAI", "BRANCH_MANAGER");
    private static final JwtRequestPostProcessor PUNE_MANAGER = user("pune.manager", "PUNE", "BRANCH_MANAGER");
    private static final JwtRequestPostProcessor ADMIN = user("arjun.admin", null, "ADMIN");
    private static final JwtRequestPostProcessor AUDITOR = user("neha.auditor", null, "AUDITOR");

    @Autowired WebApplicationContext context;
    @Autowired RoleChangeService roleChanges;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean KeycloakClient keycloak; // the real client, which a test can make fail

    MockMvc mvc;

    @BeforeEach
    void clean() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.execute("TRUNCATE access_requests, access_reviews, review_items, role_changes, outbox");
        resetRoles("ravi.teller", "TELLER");
        resetRoles("anita.loans", "LOAN_OFFICER");
    }

    // ------------------------------------------------------------ requests

    @Test
    void approvedRequestAddsTheRoleInKeycloak() throws Exception {
        long id = request(RAVI, "LOAN_OFFICER");
        assertThat(keycloak.rolesOf("ravi.teller")).doesNotContain("LOAN_OFFICER");

        mvc.perform(get("/api/access/requests/pending").with(PRIYA))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].employee").value("ravi.teller"));
        approve(PRIYA, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value("priya.manager"))
                .andExpect(jsonPath("$.active").value(true));

        assertThat(keycloak.rolesOf("ravi.teller")).contains("LOAN_OFFICER", "TELLER", "EMPLOYEE");
        assertThat(events()).satisfiesExactly(
                e -> assertThat(e).contains("ACCESS_REQUESTED", "ravi.teller"),
                e -> assertThat(e).contains("ACCESS_APPROVED", "priya.manager"),
                e -> assertThat(e).contains("ROLE_GRANTED", "system:access-governance"));
        approve(PRIYA, id).andExpect(status().isConflict());
    }

    @Test
    void loanOfficerCantBecomeLoanApprover() throws Exception {
        ask(ANITA, "LOAN_APPROVER").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("separation_of_duties"))
                .andExpect(jsonPath("$.message").value(
                        "LOAN_APPROVER can't be combined with LOAN_OFFICER (separation of duties)"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM access_requests", Integer.class)).isZero();
        assertThat(events()).singleElement().asString().contains("ACCESS_REFUSED_SEPARATION_OF_DUTIES", "anita.loans");
    }

    @Test
    void conflictIsCheckedAgainWhenApproving() throws Exception {
        long officer = request(RAVI, "LOAN_OFFICER");
        long approver = request(RAVI, "LOAN_APPROVER"); // fine so far: neither is approved
        approve(PRIYA, officer).andExpect(status().isOk());
        approve(PRIYA, approver).andExpect(status().isUnprocessableContent());

        assertThat(keycloak.rolesOf("ravi.teller")).contains("LOAN_OFFICER").doesNotContain("LOAN_APPROVER");
    }

    @Test
    void onlyTheRightPersonDecides() throws Exception {
        long id = request(RAVI, "LOAN_OFFICER");
        approve(RAVI, id).andExpect(status().isForbidden());          // no manager
        approve(PUNE_MANAGER, id).andExpect(status().isForbidden());  // other branch
        approve(AUDITOR, id).andExpect(status().isForbidden());

        long powerful = request(ANITA, "SECURITY_ANALYST", 422);      // conflicts with LOAN_OFFICER
        assertThat(powerful).isZero();
        resetRoles("ravi.teller");
        long manager = request(RAVI, "BRANCH_MANAGER");
        approve(PRIYA, manager).andExpect(status().isForbidden());    // a manager can't make managers
        approve(ADMIN, manager).andExpect(status().isOk());
    }

    @Test
    void nobodyApprovesTheirOwnRequestAndThreatDetectionHearsAboutIt() throws Exception {
        JwtRequestPostProcessor raviAsManager = user("ravi.teller", "MUMBAI", "BRANCH_MANAGER");
        long id = request(raviAsManager, "LOAN_OFFICER");
        approve(raviAsManager, id).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You cannot decide about your own request"));

        assertThat(events()).last().asString().contains("SEPARATION_OF_DUTIES_VIOLATION", "ravi.teller");
        assertThat(keycloak.rolesOf("ravi.teller")).doesNotContain("LOAN_OFFICER");
    }

    @Test
    void rejectingNeedsAReasonAndChangesNoRole() throws Exception {
        long id = request(RAVI, "LOAN_OFFICER");
        send(PRIYA, "/requests/" + id + "/reject", "{\"reason\":\"no\"}").andExpect(status().isBadRequest());
        send(PRIYA, "/requests/" + id + "/reject", "{\"reason\":\"Not needed for this position\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        assertThat(keycloak.rolesOf("ravi.teller")).doesNotContain("LOAN_OFFICER");
    }

    @Test
    void invalidAndDuplicateRequestsAreRefused() throws Exception {
        ask(RAVI, "ADMIN").andExpect(status().isBadRequest());
        ask(RAVI, "realm-admin").andExpect(status().isBadRequest());
        ask(RAVI, "TELLER").andExpect(status().isConflict());
        request(RAVI, "LOAN_OFFICER");
        ask(RAVI, "LOAN_OFFICER").andExpect(status().isConflict());
        mvc.perform(get("/api/access/roles")).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------ Keycloak down

    @Test
    void whenKeycloakFailsAfterTheDecisionTheRoleArrivesLater() throws Exception {
        long id = request(RAVI, "LOAN_OFFICER");
        doThrow(new KeycloakUnavailableException(null)).when(keycloak).addRole(anyString(), anyString());
        approve(PRIYA, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.active").value(false));
        // Not yet in Keycloak, but it already counts for separation of duties
        ask(RAVI, "LOAN_APPROVER").andExpect(status().isUnprocessableContent());

        doCallRealMethod().when(keycloak).addRole(anyString(), anyString());
        roleChanges.applyPending();
        assertThat(keycloak.rolesOf("ravi.teller")).contains("LOAN_OFFICER");
    }

    @Test
    void whenKeycloakIsDownNothingCanBeApproved() throws Exception {
        long id = request(RAVI, "LOAN_OFFICER");
        doThrow(new KeycloakUnavailableException(null)).when(keycloak).rolesOf(any());
        approve(PRIYA, id).andExpect(status().isServiceUnavailable());
        assertThat(jdbc.queryForObject("SELECT status FROM access_requests", String.class)).isEqualTo("PENDING");
    }

    // ------------------------------------------------------------ reviews

    @Test
    void quarterlyReviewListsEveryRoleAndRevokingRemovesItInKeycloak() throws Exception {
        keycloak.addRole("anita.loans", "LOAN_APPROVER"); // someone bypassed us and created a conflict in Keycloak
        long review = startReview();
        startReview(ADMIN).andExpect(status().isConflict()); // once per quarter

        mvc.perform(get("/api/access/reviews/" + review + "/items").with(AUDITOR))
                .andExpect(jsonPath("$[*].employee").value(hasItem("arjun.admin")))
                .andExpect(jsonPath("$[?(@.employee=='anita.loans' && @.role=='LOAN_APPROVER')].conflictsWith[0]")
                        .value("LOAN_OFFICER"))
                .andExpect(jsonPath("$[?(@.employee=='anita.loans' && @.role=='LOAN_APPROVER')].branches[0]").value("PUNE"));
        String priyasItems = mvc.perform(get("/api/access/reviews/" + review + "/items").with(PRIYA))
                .andExpect(jsonPath("$.length()").value(1)) // only branch roles in Mumbai, and not her own
                .andExpect(jsonPath("$[0].employee").value("ravi.teller")).andReturn().getResponse().getContentAsString();
        int raviTeller = JsonPath.read(priyasItems, "$[0].id");

        decide(PUNE_MANAGER, raviTeller, "REVOKE").andExpect(status().isForbidden());
        decide(PRIYA, raviTeller, "REVOKE").andExpect(status().isOk());
        decide(PRIYA, raviTeller, "KEEP").andExpect(status().isConflict());

        assertThat(keycloak.rolesOf("ravi.teller")).doesNotContain("TELLER").contains("EMPLOYEE");
        assertThat(events()).anySatisfy(e -> assertThat(e).contains("ROLE_REVOKED", "ravi.teller", "priya.manager"));
        mvc.perform(get("/api/access/reviews").with(AUDITOR)).andExpect(jsonPath("$[0].overdue").value(false))
                .andExpect(jsonPath("$[0].undecided").value((int) jsonItems(review) - 1));
    }

    @Test
    void adminCantReviewTheirOwnRole() throws Exception {
        long review = startReview();
        long own = jdbc.queryForObject("SELECT id FROM review_items WHERE review_id = ? AND employee = 'arjun.admin'",
                Long.class, review);
        decide(ADMIN, own, "KEEP").andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------ helpers

    private void resetRoles(String employee, String... roles) {
        for (String role : Roles.WITH_ACCESS) {
            if (List.of(roles).contains(role)) {
                keycloak.addRole(employee, role);
            } else {
                keycloak.removeRole(employee, role);
            }
        }
    }

    private long request(JwtRequestPostProcessor user, String role) throws Exception {
        return request(user, role, 201);
    }

    private long request(JwtRequestPostProcessor user, String role, int expectedStatus) throws Exception {
        String body = ask(user, role).andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString();
        return expectedStatus == 201 ? ((Number) JsonPath.read(body, "$.id")).longValue() : 0;
    }

    private ResultActions ask(JwtRequestPostProcessor user, String role) throws Exception {
        return send(user, "/requests", "{\"role\":\"%s\",\"reason\":\"Covering for a colleague on leave\"}".formatted(role));
    }

    private ResultActions approve(JwtRequestPostProcessor user, long id) throws Exception {
        return send(user, "/requests/" + id + "/approve", "");
    }

    private long startReview() throws Exception {
        String body = startReview(ADMIN).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions startReview(JwtRequestPostProcessor user) throws Exception {
        return send(user, "/reviews", "");
    }

    private ResultActions decide(JwtRequestPostProcessor user, long item, String decision) throws Exception {
        return send(user, "/reviews/items/" + item,
                "{\"decision\":\"%s\",\"note\":\"Checked with the employee\"}".formatted(decision));
    }

    private ResultActions send(JwtRequestPostProcessor user, String url, String body) throws Exception {
        return mvc.perform(post("/api/access" + url).with(user).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long jsonItems(long review) {
        return jdbc.queryForObject("SELECT count(*) FROM review_items WHERE review_id = ?", Long.class, review);
    }

    private List<String> events() {
        return jdbc.queryForList("SELECT payload FROM outbox WHERE topic = 'access-events' ORDER BY id", String.class);
    }

    private static JwtRequestPostProcessor user(String username, String branch, String role) {
        return jwt().jwt(token -> token.claim("preferred_username", username)
                        .claim("branches", branch != null ? List.of(branch) : List.of()))
                .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"), new SimpleGrantedAuthority("ROLE_" + role));
    }
}
