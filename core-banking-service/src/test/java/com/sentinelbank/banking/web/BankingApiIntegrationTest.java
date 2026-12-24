package com.sentinelbank.banking.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;
import com.sentinelbank.banking.crypto.BlindIndex;
import com.sentinelbank.banking.domain.Account;
import com.sentinelbank.banking.domain.AccountType;
import com.sentinelbank.banking.domain.Customer;
import com.sentinelbank.banking.repository.AccountRepository;
import com.sentinelbank.banking.repository.CustomerRepository;
import com.sentinelbank.banking.repository.TransferRepository;

/**
 * End-to-end tests of the banking API against a REAL PostgreSQL (in a throwaway
 * Docker container), with the real Flyway schema, encryption and security rules.
 * jwt() stands in for a Keycloak token.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "sentinelbank.seed.enabled=false",
        // Never touch a real local Kafka from a test: events just stay in the outbox (see OutboxTest)
        "sentinelbank.outbox.publisher.enabled=false",
        "spring.kafka.admin.auto-create=false",
        "sentinelbank.pii.encryption-key=" + BankingApiIntegrationTest.TEST_KEY_1,
        "sentinelbank.pii.hmac-key=" + BankingApiIntegrationTest.TEST_KEY_2
})
class BankingApiIntegrationTest {

    static final String TEST_KEY_1 = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
    static final String TEST_KEY_2 = "ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=";

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    static {
        POSTGRES.start(); // one container for the whole test class
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired WebApplicationContext context;
    @Autowired CustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired TransferRepository transfers;
    @Autowired BlindIndex blindIndex;
    @Autowired JdbcTemplate jdbc;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

        transfers.deleteAll();
        accounts.deleteAll();
        customers.deleteAll();

        Customer mumbai = customers.save(new Customer("C1001", "Aarav Sharma", "aarav@example.com",
                "483920175634", "AKRPS4821K", blindIndex.of("AKRPS4821K"), "9820011223", "MUMBAI", false));
        Customer mumbai2 = customers.save(new Customer("C1002", "Meera Nair", "meera@example.com",
                "720394856102", "BNMPN7302L", blindIndex.of("BNMPN7302L"), "9833044556", "MUMBAI", false));
        Customer pune = customers.save(new Customer("C2001", "Rohan Kulkarni", "rohan@example.com",
                "815263940172", "EGKPK6612P", blindIndex.of("EGKPK6612P"), "9822033445", "PUNE", false));

        accounts.save(new Account("SB10010001", mumbai, AccountType.SAVINGS, new BigDecimal("500000.00")));
        accounts.save(new Account("SB10020001", mumbai2, AccountType.SAVINGS, new BigDecimal("1000.00")));
        accounts.save(new Account("SB20010001", pune, AccountType.SAVINGS, new BigDecimal("2000.00")));
    }

    // ------------------------------------------------------------ customers, PII, ABAC

    @Test
    void requestWithoutTokenIsRejected() throws Exception {
        mvc.perform(get("/api/banking/customers/C1001"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("unauthorized"));
    }

    @Test
    void tellerSeesOwnBranchCustomerWithMaskedPii() throws Exception {
        mvc.perform(get("/api/banking/customers/C1001").with(employee("ravi.teller", "TELLER", "MUMBAI")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aadhaar").value("XXXX-XXXX-5634"))
                .andExpect(jsonPath("$.pan").value("XXXXXX821K"))
                .andExpect(jsonPath("$.phone").value("XXXXXX1223"))
                .andExpect(jsonPath("$.accounts[0].accountNumber").value("SB10010001"))
                .andExpect(content().string(not(containsString("483920175634"))));
    }

    @Test
    void piiIsStoredEncryptedNeverAsPlainText() {
        var row = jdbc.queryForMap(
                "SELECT aadhaar_encrypted, pan_encrypted, phone_encrypted, pan_hash FROM customers WHERE customer_number = 'C1001'");

        assertThat((String) row.get("aadhaar_encrypted")).startsWith("v1:").doesNotContain("483920175634");
        assertThat((String) row.get("pan_encrypted")).startsWith("v1:").doesNotContain("AKRPS4821K");
        assertThat((String) row.get("phone_encrypted")).startsWith("v1:").doesNotContain("9820011223");
        assertThat((String) row.get("pan_hash")).hasSize(64).doesNotContain("AKRPS4821K");
    }

    @Test
    void tellerCannotSeeCustomersOfAnotherBranch() throws Exception {
        mvc.perform(get("/api/banking/customers/C2001").with(employee("ravi.teller", "TELLER", "MUMBAI")))
                .andExpect(status().isForbidden())
                .andExpect(content().string(not(containsString("Rohan"))));
    }

    @Test
    void customerListOnlyContainsOwnBranch() throws Exception {
        mvc.perform(get("/api/banking/customers").with(employee("ravi.teller", "TELLER", "MUMBAI")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].branch").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("MUMBAI"))));
    }

    @Test
    void pageSizeIsCappedToPreventBulkScraping() throws Exception {
        mvc.perform(get("/api/banking/customers?size=10000").with(employee("ravi.teller", "TELLER", "MUMBAI")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(50));
    }

    @Test
    void searchByPanUsesTheBlindIndex() throws Exception {
        mvc.perform(get("/api/banking/customers/search?pan=akrps4821k").with(employee("ravi.teller", "TELLER", "MUMBAI")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerNumber").value("C1001"));
    }

    @Test
    void piiRevealNeedsManagerRoleAndAReason() throws Exception {
        String body = "{\"reason\":\"Customer requested KYC re-verification at branch desk\"}";

        mvc.perform(post("/api/banking/customers/C1001/pii-access").with(employee("ravi.teller", "TELLER", "MUMBAI"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/banking/customers/C1001/pii-access").with(employee("priya.manager", "BRANCH_MANAGER", "MUMBAI"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"because\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/banking/customers/C1001/pii-access").with(employee("priya.manager", "BRANCH_MANAGER", "MUMBAI"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aadhaar").value("483920175634"))
                .andExpect(jsonPath("$.accessReason").value("Customer requested KYC re-verification at branch desk"));
    }

    // ------------------------------------------------------------ transfers

    @Test
    void smallTransferCompletesImmediately() throws Exception {
        transfer("ravi.teller", "TELLER", "SB10010001", "SB20010001", "2500.00", newKey())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        assertThat(balance("SB10010001")).isEqualByComparingTo("497500.00");
        assertThat(balance("SB20010001")).isEqualByComparingTo("4500.00");
    }

    @Test
    void retryWithSameIdempotencyKeyDoesNotMoveMoneyTwice() throws Exception {
        String key = newKey();
        transfer("ravi.teller", "TELLER", "SB10010001", "SB10020001", "1000.00", key)
                .andExpect(status().isCreated());
        transfer("ravi.teller", "TELLER", "SB10010001", "SB10020001", "1000.00", key)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.replayed").value(true));

        assertThat(balance("SB10010001")).isEqualByComparingTo("499000.00");
        assertThat(transfers.count()).isEqualTo(1);
    }

    @Test
    void reusingAnIdempotencyKeyForADifferentTransferIsRejected() throws Exception {
        String key = newKey();
        transfer("ravi.teller", "TELLER", "SB10010001", "SB10020001", "1000.00", key).andExpect(status().isCreated());
        transfer("ravi.teller", "TELLER", "SB10010001", "SB10020001", "9999.00", key).andExpect(status().isConflict());
    }

    @Test
    void transferWithoutIdempotencyKeyIsRejected() throws Exception {
        mvc.perform(post("/api/banking/transfers").with(employee("ravi.teller", "TELLER", "MUMBAI"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferJson("SB10010001", "SB10020001", "10.00")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required header: Idempotency-Key"));
    }

    @Test
    void insufficientFundsIsRejectedAndNothingMoves() throws Exception {
        transfer("ravi.teller", "TELLER", "SB10020001", "SB10010001", "5000.00", newKey())
                .andExpect(status().isUnprocessableContent());

        assertThat(balance("SB10020001")).isEqualByComparingTo("1000.00");
    }

    @Test
    void tellerCannotSendMoneyFromAnotherBranchesAccount() throws Exception {
        transfer("ravi.teller", "TELLER", "SB20010001", "SB10010001", "100.00", newKey())
                .andExpect(status().isForbidden());

        assertThat(balance("SB20010001")).isEqualByComparingTo("2000.00");
    }

    @Test
    void largeTransferWaitsForASecondPersonToApprove() throws Exception {
        String response = transfer("ravi.teller", "TELLER", "SB10010001", "SB10020001", "300000.00", newKey())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andReturn().getResponse().getContentAsString();
        String reference = JsonPath.read(response, "$.reference");

        // No money has moved yet
        assertThat(balance("SB10010001")).isEqualByComparingTo("500000.00");

        // The teller can't approve (wrong role)...
        mvc.perform(post("/api/banking/transfers/" + reference + "/approve").with(employee("ravi.teller", "TELLER", "MUMBAI")))
                .andExpect(status().isForbidden());

        // ...a manager can
        mvc.perform(post("/api/banking/transfers/" + reference + "/approve").with(employee("priya.manager", "BRANCH_MANAGER", "MUMBAI")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.reviewedBy").value("priya.manager"));

        assertThat(balance("SB10010001")).isEqualByComparingTo("200000.00");
        assertThat(balance("SB10020001")).isEqualByComparingTo("301000.00");

        // Approving twice does nothing
        mvc.perform(post("/api/banking/transfers/" + reference + "/approve").with(employee("vikram.manager", "BRANCH_MANAGER", "MUMBAI")))
                .andExpect(status().isConflict());
        assertThat(balance("SB10010001")).isEqualByComparingTo("200000.00");
    }

    @Test
    void managerCannotApproveTheirOwnTransfer() throws Exception {
        String response = transfer("priya.manager", "BRANCH_MANAGER", "SB10010001", "SB10020001", "250000.00", newKey())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andReturn().getResponse().getContentAsString();
        String reference = JsonPath.read(response, "$.reference");

        mvc.perform(post("/api/banking/transfers/" + reference + "/approve").with(employee("priya.manager", "BRANCH_MANAGER", "MUMBAI")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(containsString("maker-checker")));

        assertThat(balance("SB10010001")).isEqualByComparingTo("500000.00");
    }

    @Test
    void managerOfAnotherBranchCannotApprove() throws Exception {
        String response = transfer("ravi.teller", "TELLER", "SB10010001", "SB10020001", "300000.00", newKey())
                .andReturn().getResponse().getContentAsString();
        String reference = JsonPath.read(response, "$.reference");

        mvc.perform(post("/api/banking/transfers/" + reference + "/approve").with(employee("pune.manager", "BRANCH_MANAGER", "PUNE")))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------ helpers

    /** A fake Keycloak token: username, one role, one branch. */
    private static JwtRequestPostProcessor employee(String username, String role, String branch) {
        return jwt()
                .jwt(token -> token.subject(UUID.randomUUID().toString())
                        .claim("preferred_username", username)
                        .claim("branches", List.of(branch)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role), new SimpleGrantedAuthority("ROLE_EMPLOYEE"));
    }

    private org.springframework.test.web.servlet.ResultActions transfer(String user, String role, String from, String to,
                                                                      String amount, String key) throws Exception {
        return mvc.perform(post("/api/banking/transfers").with(employee(user, role, "MUMBAI"))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(transferJson(from, to, amount)));
    }

    private static String transferJson(String from, String to, String amount) {
        return "{\"fromAccount\":\"%s\",\"toAccount\":\"%s\",\"amount\":%s}".formatted(from, to, amount);
    }

    private BigDecimal balance(String accountNumber) {
        return accounts.findByAccountNumber(accountNumber).orElseThrow().getBalance();
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

}
