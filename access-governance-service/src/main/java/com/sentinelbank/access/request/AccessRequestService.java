package com.sentinelbank.access.request;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.access.change.RoleChangeRepository;
import com.sentinelbank.access.change.RoleChangeService;
import com.sentinelbank.access.config.AccessEventPublisher;
import com.sentinelbank.access.policy.ApprovalPolicy;
import com.sentinelbank.access.policy.GovernanceExceptions.ConflictException;
import com.sentinelbank.access.policy.GovernanceExceptions.NotFoundException;
import com.sentinelbank.access.policy.GovernanceExceptions.NotYourDecisionException;
import com.sentinelbank.access.policy.GovernanceExceptions.SeparationOfDutiesException;
import com.sentinelbank.common.security.SeparationOfDuties;
import com.sentinelbank.access.request.AccessRequest.Status;
import com.sentinelbank.common.web.Employee;

/**
 * Asking for a role, and deciding about it.
 *
 * Refusals are thrown as exceptions but must stay on record, so these methods
 * don't roll back for them (noRollbackFor).
 */
@Service
public class AccessRequestService {

    private final AccessRequestRepository requests;
    private final RoleChangeRepository changes;
    private final RoleChangeService roles;
    private final AccessEventPublisher events;

    AccessRequestService(AccessRequestRepository requests, RoleChangeRepository changes, RoleChangeService roles,
                         AccessEventPublisher events) {
        this.requests = requests;
        this.changes = changes;
        this.roles = roles;
        this.events = events;
    }

    @Transactional(noRollbackFor = SeparationOfDutiesException.class)
    public AccessRequest create(Employee employee, String role, String reason) {
        String username = employee.username();
        changes.lockEmployee(username);
        // From Keycloak, not from the token: the token can be up to 5 minutes old
        Set<String> held = roles.effectiveRoles(username);
        if (held.contains(role)) {
            throw new ConflictException("You already have the role " + role);
        }
        if (requests.hasPending(username, role)) {
            throw new ConflictException("You already have a pending request for " + role);
        }
        requireNoConflict(username, username, role, held);

        long id = requests.insert(username, role, reason, employee.branches());
        events.success(username, "ACCESS_REQUESTED", "access request", id, Map.of("role", role, "reason", reason));
        return requests.find(id).orElseThrow();
    }

    public List<AccessRequest> mine(Employee employee) {
        return requests.ofEmployee(employee.username());
    }

    /** Only the requests this person may decide about. */
    public List<AccessRequest> waitingFor(Employee decider) {
        return requests.pending().stream().filter(request -> mayDecide(decider, request)).toList();
    }

    @Transactional(noRollbackFor = {SeparationOfDutiesException.class, NotYourDecisionException.class})
    public void approve(Employee decider, long id) {
        AccessRequest request = pendingRequest(decider, id);
        // Checked again: the employee may have got another role since asking
        Set<String> held = roles.effectiveRoles(request.employee());
        requireNoConflict(decider.username(), request.employee(), request.role(), held);

        requests.decide(id, Status.APPROVED, decider.username(), null);
        changes.grant(request.employee(), request.role(), id, decider.username());
        events.success(decider.username(), "ACCESS_APPROVED", "access request", id,
                Map.of("employee", request.employee(), "role", request.role()));
    }

    @Transactional(noRollbackFor = NotYourDecisionException.class)
    public void reject(Employee decider, long id, String reason) {
        AccessRequest request = pendingRequest(decider, id);
        requests.decide(id, Status.REJECTED, decider.username(), reason);
        events.success(decider.username(), "ACCESS_REJECTED", "access request", id,
                Map.of("employee", request.employee(), "role", request.role(), "reason", reason));
    }

    public AccessRequest get(long id) {
        return requests.find(id).orElseThrow(NotFoundException::new);
    }

    /** Checks that this person may decide, and locks the employee so that nobody else does at the same time. */
    private AccessRequest pendingRequest(Employee decider, long id) {
        AccessRequest request = get(id);
        if (decider.username().equals(request.employee())) {
            // Threat detection counts this as a warning sign
            events.refused(decider.username(), "SEPARATION_OF_DUTIES_VIOLATION", "access request", id,
                    Map.of("role", request.role()));
            throw new NotYourDecisionException("You cannot decide about your own request");
        }
        if (!mayDecide(decider, request)) {
            events.denied(decider.username(), "access request " + id, "NOT_THE_APPROVER");
            throw new NotYourDecisionException("This request is not yours to decide");
        }
        changes.lockEmployee(request.employee());
        // Read again: someone may have decided while we waited for the lock
        AccessRequest current = get(id);
        if (current.status() != Status.PENDING) {
            throw new ConflictException("This request is already " + current.status());
        }
        return current;
    }

    private void requireNoConflict(String actor, String employee, String role, Set<String> held) {
        List<String> conflicts = SeparationOfDuties.conflicts(role, held);
        if (!conflicts.isEmpty()) {
            events.refused(actor, "ACCESS_REFUSED_SEPARATION_OF_DUTIES", "employee", employee,
                    Map.of("role", role, "conflictsWith", conflicts));
            throw new SeparationOfDutiesException(role, conflicts);
        }
    }

    private static boolean mayDecide(Employee decider, AccessRequest request) {
        return ApprovalPolicy.mayDecide(decider, request.employee(), request.role(), request.branches());
    }
}
