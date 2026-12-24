package com.sentinelbank.banking.domain;

public enum TransferStatus {
    /** Money has moved. */
    COMPLETED,
    /** Above the approval threshold: waiting for a second person (maker-checker). */
    PENDING_APPROVAL,
    /** A reviewer refused it. No money moved. */
    REJECTED
}
