package com.sentinelbank.ai.search;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Every action the services report, with what it means. The AI picks from this list.
 * Add new actions here, or nobody can ask about them.
 */
public enum LoggedAction {

    LIST_CUSTOMERS("opened a page of the customer list"),
    VIEW_CUSTOMER("opened one customer"),
    SEARCH_CUSTOMER("looked a customer up by PAN"),
    REVEAL_PII("revealed a customer's unmasked personal data"),
    VIEW_ACCOUNT("opened one account"),
    TRANSFER_PENDING_APPROVAL("started a large money transfer that needs approval"),
    TRANSFER_COMPLETED("made a money transfer"),
    TRANSFER_APPROVED("approved a transfer"),
    TRANSFER_REJECTED("rejected a transfer"),
    ACCESS_DENIED("was refused access to something"),
    SEPARATION_OF_DUTIES_VIOLATION("tried to approve their own transfer or request"),
    RATE_LIMITED("sent too many requests"),
    BLOCKED_USER_REQUEST("sent a request while blocked"),
    ACCESS_REQUESTED("asked for a role"),
    ACCESS_APPROVED("approved a role request"),
    ACCESS_REJECTED("rejected a role request"),
    ACCESS_REFUSED_SEPARATION_OF_DUTIES("a role was refused because it conflicts with another role"),
    ROLE_GRANTED("an employee got a role (resource = the employee)"),
    ROLE_REVOKED("an employee lost a role (resource = the employee)"),
    ROLE_CHANGE_FAILED("a role change was impossible"),
    ACCESS_REVIEW_STARTED("a quarterly access review started"),
    ACCESS_REVIEWED("confirmed or removed a role in an access review"),
    USER_BLOCKED("an employee was blocked (resource = the employee)"),
    USER_UNBLOCKED("an employee was unblocked (resource = the employee)"),
    INCIDENT_RESOLVED("closed a security incident"),
    SEARCH_AUDIT_LOG("searched the audit log"),
    VIEW_AUDIT_ENTRY("opened an audit log entry"),
    VERIFY_AUDIT_CHAIN("verified the audit log"),
    COMPLIANCE_CHECK_RUN("the compliance checks ran"),
    COMPLIANCE_VIOLATION("a compliance check found a problem (resource = the employee)"),
    COMPLIANCE_VIOLATION_RESOLVED("a compliance problem is gone (resource = the employee)"),
    COMPLIANCE_REPORT_DOWNLOADED("downloaded a compliance report"),
    LIVE_ALERTS_OPENED("opened the live security alerts"),
    AI_LOG_SEARCH("asked the AI a question about the log"),
    AI_INCIDENT_SUMMARY("read an AI incident summary"),
    AI_RISK_EXPLANATION("asked the AI to explain an employee's risk score");

    private final String meaning;

    LoggedAction(String meaning) {
        this.meaning = meaning;
    }

    static String describeAll() {
        return Arrays.stream(values()).map(action -> "- " + action + ": " + action.meaning)
                .collect(Collectors.joining("\n"));
    }
}
