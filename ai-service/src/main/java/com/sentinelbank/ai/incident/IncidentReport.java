package com.sentinelbank.ai.incident;

import java.time.Instant;

import com.sentinelbank.common.event.ThreatAlert;

/** The facts from threat detection, and the AI's summary of them. summary is null while the AI is unavailable. */
public record IncidentReport(ThreatAlert alert, String summary, Instant summarizedAt) {
}
