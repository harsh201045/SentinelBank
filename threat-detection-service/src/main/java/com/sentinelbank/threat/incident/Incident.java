package com.sentinelbank.threat.incident;

import java.time.Instant;

/** A case for the security team. The last four fields are null while it is open. */
public record Incident(
        long id,
        String employee,
        Status status,
        Severity severity,
        int peakScore,
        Instant openedAt,
        Instant updatedAt,
        Verdict verdict,
        String note,
        String resolvedBy,
        Instant resolvedAt) {

    public enum Status { OPEN, RESOLVED }

    /** CRITICAL: the score was high enough to block the employee. */
    public enum Severity { HIGH, CRITICAL }

    public enum Verdict { FALSE_POSITIVE, CONFIRMED_THREAT }
}
