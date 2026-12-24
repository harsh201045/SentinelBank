package com.sentinelbank.common.security;

import static com.sentinelbank.common.security.Roles.ADMIN;
import static com.sentinelbank.common.security.Roles.AUDITOR;
import static com.sentinelbank.common.security.Roles.BRANCH_MANAGER;
import static com.sentinelbank.common.security.Roles.LOAN_APPROVER;
import static com.sentinelbank.common.security.Roles.LOAN_OFFICER;
import static com.sentinelbank.common.security.Roles.SECURITY_ANALYST;
import static com.sentinelbank.common.security.Roles.TELLER;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Pairs of roles one person must never have together, because they could commit
 * fraud alone and nobody would notice.
 */
public final class SeparationOfDuties {

    private static final List<Set<String>> CONFLICTS = List.of(
            // Whoever creates something must not be the one who approves it
            Set.of(LOAN_OFFICER, LOAN_APPROVER),
            Set.of(TELLER, BRANCH_MANAGER),
            // Auditors and security staff must be independent of the work they check
            Set.of(AUDITOR, TELLER),
            Set.of(AUDITOR, LOAN_OFFICER),
            Set.of(AUDITOR, LOAN_APPROVER),
            Set.of(AUDITOR, BRANCH_MANAGER),
            Set.of(AUDITOR, SECURITY_ANALYST),
            Set.of(AUDITOR, ADMIN),
            Set.of(SECURITY_ANALYST, TELLER),
            Set.of(SECURITY_ANALYST, LOAN_OFFICER),
            Set.of(SECURITY_ANALYST, LOAN_APPROVER),
            Set.of(SECURITY_ANALYST, BRANCH_MANAGER),
            // Whoever gives out access must not use it for banking
            Set.of(ADMIN, TELLER),
            Set.of(ADMIN, LOAN_OFFICER),
            Set.of(ADMIN, LOAN_APPROVER),
            Set.of(ADMIN, BRANCH_MANAGER));

    private SeparationOfDuties() {
    }

    /** Which of these roles can't be combined with the given one? Sorted, empty if none. */
    public static List<String> conflicts(String role, Collection<String> heldRoles) {
        return heldRoles.stream()
                .filter(held -> !held.equals(role) && CONFLICTS.contains(Set.of(role, held)))
                .sorted().toList();
    }
}
