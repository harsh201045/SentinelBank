package com.sentinelbank.access.change;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.sentinelbank.access.change.RoleChangeRepository.RoleChange;
import com.sentinelbank.access.change.RoleChangeRepository.Type;
import com.sentinelbank.access.config.AccessEventPublisher;
import com.sentinelbank.common.keycloak.KeycloakClient;
import com.sentinelbank.common.keycloak.KeycloakExceptions.UnknownInKeycloakException;

/**
 * Carries out decided role changes in Keycloak.
 *
 * A decision and its role change are saved first, in one transaction. Only then is
 * Keycloak called. So a role is never given without a record of who approved it, and
 * if Keycloak is down, the change simply happens later.
 */
@Service
public class RoleChangeService {

    private static final Logger log = LoggerFactory.getLogger(RoleChangeService.class);

    private final RoleChangeRepository changes;
    private final KeycloakClient keycloak;
    private final AccessEventPublisher events;
    private final TransactionTemplate transaction;

    public RoleChangeService(RoleChangeRepository changes, KeycloakClient keycloak, AccessEventPublisher events,
                             PlatformTransactionManager transactionManager) {
        this.changes = changes;
        this.keycloak = keycloak;
        this.events = events;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** The employee's roles once everything already decided has reached Keycloak. */
    public Set<String> effectiveRoles(String employee) {
        Set<String> roles = new HashSet<>(keycloak.rolesOf(employee));
        for (RoleChange change : changes.pendingOf(employee)) {
            if (change.type() == Type.GRANT) {
                roles.add(change.role());
            } else {
                roles.remove(change.role());
            }
        }
        return roles;
    }

    /** Called right after a decision, and regularly for whatever didn't work then. Never throws. */
    @Scheduled(fixedDelayString = "${sentinelbank.governance.role-change-interval}")
    public void applyPending() {
        Set<String> failed = new HashSet<>();
        for (RoleChange change : changes.pending()) {
            if (failed.contains(change.employee())) {
                continue; // keep one employee's changes in order
            }
            try {
                transaction.executeWithoutResult(tx -> apply(change.id()));
            } catch (RuntimeException e) {
                failed.add(change.employee());
                log.error("Role change {} didn't work, will be retried: {}", change.id(), e.toString());
            }
        }
    }

    private void apply(long id) {
        // Read again with a lock: another thread may have done it already
        RoleChange change = changes.findPending(id).orElse(null);
        if (change == null) {
            return;
        }
        boolean grant = change.type() == Type.GRANT;
        Map<String, Object> details = Map.of("role", change.role(), "decidedBy", change.decidedBy());
        try {
            if (grant) {
                keycloak.addRole(change.employee(), change.role());
            } else {
                keycloak.removeRole(change.employee(), change.role());
            }
            changes.finish(id, "DONE");
            events.success(AccessEventPublisher.SYSTEM, grant ? "ROLE_GRANTED" : "ROLE_REVOKED", "employee",
                    change.employee(), details);
        } catch (UnknownInKeycloakException e) {
            // Retrying can't help, e.g. the employee left and the account was deleted
            changes.finish(id, "FAILED");
            events.refused(AccessEventPublisher.SYSTEM, "ROLE_CHANGE_FAILED", "employee", change.employee(), details);
            log.error("Role change {} is impossible: {}", id, e.getMessage());
        }
    }
}
