package com.sentinelbank.threat.detection;

import java.time.Instant;

/** One rule that fired for an employee, with an explanation for the analyst. */
public record RiskSignal(String rule, int points, String description, Instant occurredAt) {
}
