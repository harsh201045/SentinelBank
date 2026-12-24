package com.sentinelbank.compliance.check;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.sentinelbank.compliance.check.ComplianceRules.Employee;
import com.sentinelbank.compliance.config.ComplianceProperties;
import com.sentinelbank.compliance.history.EmployeeHistory.HeldRole;

class ComplianceRulesTest {

    private static final Instant NOW = Instant.parse("2027-06-01T04:00:00Z");
    private static final Instant LONG_AGO = daysAgo(300);

    private final ComplianceRules rules = new ComplianceRules(new ComplianceProperties("-", 90, 2));

    @Test
    void normalEmployeeHasNoFindings() {
        assertThat(check(LONG_AGO, daysAgo(1), LONG_AGO, "TELLER")).isEmpty();
    }

    @Test
    void conflictingRolesAreReportedOncePerPair() {
        assertThat(check(LONG_AGO, NOW, LONG_AGO, "LOAN_OFFICER", "LOAN_APPROVER")).singleElement().satisfies(f -> {
            assertThat(f.rule()).isEqualTo(Rule.SEPARATION_OF_DUTIES);
            assertThat(f.subject()).isEqualTo("LOAN_APPROVER + LOAN_OFFICER");
        });
    }

    @Test
    void moreThanTwoRolesAreExcessAccess() {
        assertThat(check(LONG_AGO, NOW, LONG_AGO, "BRANCH_MANAGER", "LOAN_APPROVER")).isEmpty();
        assertThat(check(LONG_AGO, NOW, LONG_AGO, "TELLER", "LOAN_APPROVER", "BRANCH_MANAGER"))
                .extracting(Finding::rule).contains(Rule.EXCESS_ACCESS);
    }

    @Test
    void unknownRoleHasNoApproval() {
        Employee employee = new Employee("ravi", LONG_AGO, new TreeSet<>(List.of("TELLER", "LOAN_OFFICER")));
        assertThat(rules.check(employee, Set.of(new HeldRole("ravi", "TELLER")), Map.of("ravi", NOW), LONG_AGO, NOW))
                .singleElement().satisfies(f -> {
                    assertThat(f.rule()).isEqualTo(Rule.ROLE_WITHOUT_APPROVAL);
                    assertThat(f.subject()).isEqualTo("LOAN_OFFICER");
                });
    }

    @Test
    void inactiveOnlyIfWeWatchedLongEnough() {
        assertThat(check(LONG_AGO, daysAgo(91), LONG_AGO, "TELLER")).extracting(Finding::rule)
                .containsExactly(Rule.INACTIVE_USER);
        assertThat(check(LONG_AGO, null, LONG_AGO, "TELLER")).extracting(Finding::rule)
                .containsExactly(Rule.INACTIVE_USER);
        assertThat(check(LONG_AGO, daysAgo(89), LONG_AGO, "TELLER")).isEmpty();
        assertThat(check(daysAgo(10), null, LONG_AGO, "TELLER")).isEmpty(); // new account
        assertThat(check(LONG_AGO, null, daysAgo(10), "TELLER")).isEmpty(); // new monitoring
    }

    private List<Finding> check(Instant created, Instant active, Instant monitoringSince, String... roles) {
        Employee employee = new Employee("ravi", created, new TreeSet<>(Arrays.asList(roles)));
        Set<HeldRole> known = Arrays.stream(roles).map(role -> new HeldRole("ravi", role)).collect(Collectors.toSet());
        return rules.check(employee, known, active == null ? Map.of() : Map.of("ravi", active), monitoringSince, NOW);
    }

    private static Instant daysAgo(int days) {
        return NOW.minus(Duration.ofDays(days));
    }
}
