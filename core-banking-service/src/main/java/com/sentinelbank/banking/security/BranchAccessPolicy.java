package com.sentinelbank.banking.security;

import org.springframework.stereotype.Component;

import com.sentinelbank.banking.service.BankingExceptions.BranchAccessDeniedException;

/**
 * Attribute-Based Access Control (ABAC).
 *
 * Roles (RBAC) answer "is this person a teller?".
 * This policy answers "is this teller allowed to see THIS customer?": only if
 * the customer belongs to one of the teller's branches.
 *
 * Example: ravi.teller (MUMBAI) can view Mumbai customers, but gets 403 for
 * Pune customers, even though he has the TELLER role.
 */
@Component
public class BranchAccessPolicy {

    public void requireAccess(CurrentEmployee employee, String branch) {
        if (!employee.belongsTo(branch)) {
            throw new BranchAccessDeniedException(branch);
        }
    }
}
