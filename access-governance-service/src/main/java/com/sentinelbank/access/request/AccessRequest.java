package com.sentinelbank.access.request;

import java.time.Instant;
import java.util.List;

/** active: the role has arrived in Keycloak. The employee gets it with their next token (at most 5 minutes). */
public record AccessRequest(
        long id,
        String employee,
        String role,
        String reason,
        List<String> branches,
        Status status,
        Instant requestedAt,
        String decidedBy,
        String decisionNote,
        Instant decidedAt,
        boolean active) {

    public enum Status { PENDING, APPROVED, REJECTED }
}
