package com.sentinelbank.common.security;

import java.util.List;

/**
 * Bank roles, as defined in the Keycloak "sentinelbank" realm.
 * Spring Security sees them as "ROLE_" + name (e.g. ROLE_TELLER).
 */
public final class Roles {

    public static final String EMPLOYEE = "EMPLOYEE";
    public static final String TELLER = "TELLER";
    public static final String LOAN_OFFICER = "LOAN_OFFICER";
    public static final String LOAN_APPROVER = "LOAN_APPROVER";
    public static final String BRANCH_MANAGER = "BRANCH_MANAGER";
    public static final String SECURITY_ANALYST = "SECURITY_ANALYST";
    public static final String AUDITOR = "AUDITOR";
    public static final String ADMIN = "ADMIN";

    /** Every role that gives access to something. EMPLOYEE only means "works here". */
    public static final List<String> WITH_ACCESS =
            List.of(TELLER, LOAN_OFFICER, LOAN_APPROVER, BRANCH_MANAGER, SECURITY_ANALYST, AUDITOR, ADMIN);

    private Roles() {
    }
}
