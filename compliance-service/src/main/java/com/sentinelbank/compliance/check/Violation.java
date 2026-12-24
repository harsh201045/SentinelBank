package com.sentinelbank.compliance.check;

import java.time.Instant;

/** A finding over time: from the check that first found it to the check that no longer did. */
public record Violation(long id, Rule rule, String severity, String employee, String subject, String description,
                        Instant foundAt, Instant resolvedAt) {
}
