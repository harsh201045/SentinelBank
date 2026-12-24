package com.sentinelbank.access.policy;

import static com.sentinelbank.common.security.Roles.ADMIN;
import static com.sentinelbank.common.security.Roles.AUDITOR;
import static com.sentinelbank.common.security.Roles.BRANCH_MANAGER;
import static com.sentinelbank.common.security.Roles.LOAN_APPROVER;
import static com.sentinelbank.common.security.Roles.LOAN_OFFICER;
import static com.sentinelbank.common.security.Roles.SECURITY_ANALYST;
import static com.sentinelbank.common.security.Roles.TELLER;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import com.sentinelbank.common.web.Employee;

/**
 * Who may decide about whose roles. Used for requests and for access reviews.
 *
 *  - Branch roles: a manager of the employee's own branch, or an admin.
 *  - Powerful roles (manager, analyst, auditor, admin): an admin only.
 *  - Your own roles: never you, whatever your role.
 */
public final class ApprovalPolicy {

    private static final Set<String> BRANCH_ROLES = Set.of(TELLER, LOAN_OFFICER, LOAN_APPROVER);

    /** ADMIN is missing on purpose: nobody can ask for it here. */
    public static final List<String> REQUESTABLE_ROLES =
            List.of(TELLER, LOAN_OFFICER, LOAN_APPROVER, BRANCH_MANAGER, SECURITY_ANALYST, AUDITOR);

    private ApprovalPolicy() {
    }

    public static boolean mayDecide(Employee decider, String employee, String role, Collection<String> employeeBranches) {
        if (decider.username().equals(employee)) {
            return false;
        }
        return decider.hasRole(ADMIN)
                || decider.hasRole(BRANCH_MANAGER) && BRANCH_ROLES.contains(role)
                && !Collections.disjoint(decider.branches(), employeeBranches);
    }
}
