package com.sentinelbank.audit.chain;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonRawValue;

/** One link of the chain, exactly as stored. */
public record AuditEntry(
        long sequence,
        UUID eventId,
        String source,
        Instant occurredAt,
        Instant recordedAt,
        String correlationId,
        String clientIp,
        String actor,
        String action,
        String resourceType,
        String resourceId,
        String branch,
        String outcome,
        // Already JSON (checked when it was stored), so it goes into the API response as it is
        @JsonRawValue String details,
        String previousHash,
        String hash) {

    AuditEntry withHash(String newHash) {
        return new AuditEntry(sequence, eventId, source, occurredAt, recordedAt, correlationId, clientIp, actor,
                action, resourceType, resourceId, branch, outcome, details, previousHash, newHash);
    }
}
