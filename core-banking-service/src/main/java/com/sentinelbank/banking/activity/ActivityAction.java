package com.sentinelbank.banking.activity;

/**
 * Everything an employee can do in core banking that the security team wants to know about.
 * Every one of these becomes a Kafka event for the Audit and Threat Detection services.
 */
public enum ActivityAction {
    LIST_CUSTOMERS(false),
    VIEW_CUSTOMER(false),
    SEARCH_CUSTOMER(false),
    REVEAL_PII(true),
    VIEW_ACCOUNT(false),
    TRANSFER_COMPLETED(false),
    TRANSFER_PENDING_APPROVAL(false),
    TRANSFER_APPROVED(false),
    TRANSFER_REJECTED(false),
    ACCESS_DENIED(true),
    SEPARATION_OF_DUTIES_VIOLATION(true);

    /** Sensitive actions are logged at WARN so they stand out. */
    private final boolean sensitive;

    ActivityAction(boolean sensitive) {
        this.sensitive = sensitive;
    }

    public boolean isSensitive() {
        return sensitive;
    }
}
