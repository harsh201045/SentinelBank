package com.sentinelbank.compliance.check;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;

import org.springframework.stereotype.Component;

import com.sentinelbank.common.security.SeparationOfDuties;
import com.sentinelbank.compliance.config.ComplianceProperties;
import com.sentinelbank.compliance.history.EmployeeHistory.HeldRole;

/** The rules themselves: no database, no Keycloak, so they are easy to read and to test. */
@Component
public class ComplianceRules {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    /** An enabled account with at least one role that gives access. */
    public record Employee(String username, Instant createdAt, SortedSet<String> roles) {
    }

    private final int maxRoles;
    private final Duration inactiveAfter;

    public ComplianceRules(ComplianceProperties properties) {
        this.maxRoles = properties.maxRoles();
        this.inactiveAfter = Duration.ofDays(properties.inactiveAfterDays());
    }

    public List<Finding> check(Employee employee, Set<HeldRole> knownRoles, Map<String, Instant> lastActive,
                               Instant monitoringSince, Instant now) {
        List<Finding> findings = new ArrayList<>();
        String name = employee.username();

        for (String role : employee.roles()) {
            for (String other : SeparationOfDuties.conflicts(role, employee.roles())) {
                if (role.compareTo(other) < 0) { // each pair once
                    findings.add(new Finding(Rule.SEPARATION_OF_DUTIES, name, role + " + " + other,
                            "Has both " + role + " and " + other));
                }
            }
            if (!knownRoles.contains(new HeldRole(name, role))) {
                findings.add(new Finding(Rule.ROLE_WITHOUT_APPROVAL, name, role,
                        "Has the role " + role + " without an approved request"));
            }
        }
        if (employee.roles().size() > maxRoles) {
            findings.add(new Finding(Rule.EXCESS_ACCESS, name, "", "Has " + employee.roles().size() + " roles: "
                    + String.join(", ", employee.roles())));
        }

        Instant active = lastActive.get(name);
        // New accounts, and times we didn't watch yet, don't count as inactive
        Instant quietSince = latest(active, latest(employee.createdAt(), monitoringSince));
        if (quietSince.plus(inactiveAfter).isBefore(now)) {
            findings.add(new Finding(Rule.INACTIVE_USER, name, "", active != null
                    ? "Last active on " + active.atZone(ZONE).toLocalDate()
                    : "No activity since monitoring began on " + quietSince.atZone(ZONE).toLocalDate()));
        }
        return findings;
    }

    private static Instant latest(Instant a, Instant b) {
        return a != null && a.isAfter(b) ? a : b;
    }
}
