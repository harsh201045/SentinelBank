package com.sentinelbank.banking.domain;

public enum AccountStatus {
    ACTIVE,
    /** Frozen accounts can't send or receive money (e.g. during a fraud investigation). */
    FROZEN,
    CLOSED
}
