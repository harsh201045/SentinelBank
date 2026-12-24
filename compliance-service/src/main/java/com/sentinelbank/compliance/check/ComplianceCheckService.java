package com.sentinelbank.compliance.check;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.sentinelbank.common.keycloak.KeycloakClient;
import com.sentinelbank.common.keycloak.KeycloakClient.Account;
import com.sentinelbank.common.security.Roles;
import com.sentinelbank.compliance.ComplianceExceptions.CheckAlreadyRunningException;
import com.sentinelbank.compliance.check.ComplianceRules.Employee;
import com.sentinelbank.compliance.config.ComplianceEventPublisher;
import com.sentinelbank.compliance.history.EmployeeHistory;
import com.sentinelbank.compliance.history.EmployeeHistory.HeldRole;

/**
 * Compares the roles that are really in Keycloak with the rules. It only reports: a person fixes
 * the problem, and the next check notices that it is gone.
 */
@Service
public class ComplianceCheckService {

    private static final Logger log = LoggerFactory.getLogger(ComplianceCheckService.class);

    private record Key(Rule rule, String employee, String subject) {
    }

    private final KeycloakClient keycloak;
    private final ComplianceRules rules;
    private final EmployeeHistory history;
    private final ViolationRepository violations;
    private final ComplianceEventPublisher events;
    private final TransactionTemplate transaction;

    public ComplianceCheckService(KeycloakClient keycloak, ComplianceRules rules, EmployeeHistory history,
                                  ViolationRepository violations, ComplianceEventPublisher events,
                                  PlatformTransactionManager transactionManager) {
        this.keycloak = keycloak;
        this.rules = rules;
        this.history = history;
        this.violations = violations;
        this.events = events;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Scheduled(cron = "${sentinelbank.compliance.check-cron}", zone = "Asia/Kolkata")
    void runIfNotDoneToday() {
        Instant midnight = LocalDate.now(ComplianceRules.ZONE).atStartOfDay(ComplianceRules.ZONE).toInstant();
        if (!violations.runsBetween(midnight, Instant.now()).isEmpty()) {
            return;
        }
        try {
            run(ComplianceEventPublisher.SYSTEM);
        } catch (RuntimeException e) {
            log.error("The daily compliance check failed. It will be tried again in an hour", e);
        }
    }

    /** All or nothing: if Keycloak fails halfway, no violation is wrongly marked as resolved. */
    public CheckRun run(String startedBy) {
        return transaction.execute(tx -> {
            if (!violations.tryLock()) {
                throw new CheckAlreadyRunningException();
            }
            return check(startedBy);
        });
    }

    private CheckRun check(String startedBy) {
        Instant now = Instant.now();
        Map<String, Employee> employees = new TreeMap<>();
        Set<HeldRole> held = new HashSet<>();
        for (String role : Roles.WITH_ACCESS) {
            for (Account account : keycloak.employeesWithRole(role)) {
                held.add(new HeldRole(account.username(), role));
                if (account.enabled()) { // nobody can log in with a disabled account
                    employees.computeIfAbsent(account.username(),
                            name -> new Employee(name, account.createdAt(), new TreeSet<>())).roles().add(role);
                }
            }
        }
        if (!violations.everRan()) {
            history.know(held, now); // we can't know how roles from before our time were given
        }
        history.forgetRolesNotIn(held, now);

        Set<HeldRole> known = history.knownRoles();
        Map<String, Instant> lastActive = history.lastActive();
        Instant monitoringSince = history.monitoringSince();
        List<Finding> findings = new ArrayList<>();
        employees.values().forEach(employee ->
                findings.addAll(rules.check(employee, known, lastActive, monitoringSince, now)));

        Map<Key, Violation> open = new HashMap<>();
        violations.open().forEach(v -> open.put(new Key(v.rule(), v.employee(), v.subject()), v));
        int added = 0;
        for (Finding finding : findings) {
            Violation existing = open.remove(new Key(finding.rule(), finding.employee(), finding.subject()));
            if (existing == null) {
                long id = violations.insert(finding, now);
                report("COMPLIANCE_VIOLATION", id, finding.rule(), finding.employee(), finding.description());
                added++;
            } else if (!existing.description().equals(finding.description())) {
                violations.updateDescription(existing.id(), finding.description());
            }
        }
        // Whatever is left was found before, but not anymore
        for (Violation gone : open.values()) {
            violations.resolve(gone.id(), now);
            report("COMPLIANCE_VIOLATION_RESOLVED", gone.id(), gone.rule(), gone.employee(), gone.description());
        }

        CheckRun run = violations.insertRun(startedBy, now, employees.size(), added, open.size(), findings.size());
        events.checkRun(startedBy, run.id(), Map.of("employees", run.employeesChecked(), "new", added,
                "resolved", open.size(), "open", findings.size()));
        log.info("Compliance check {}: {} employees, {} new, {} resolved, {} open", run.id(), employees.size(), added,
                open.size(), findings.size());
        return run;
    }

    private void report(String action, long id, Rule rule, String employee, String description) {
        events.finding(action, employee, Map.of("violationId", id, "rule", rule.name(), "severity", rule.severity(),
                "description", description));
    }
}
