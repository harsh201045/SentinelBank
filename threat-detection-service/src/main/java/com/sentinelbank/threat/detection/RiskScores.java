package com.sentinelbank.threat.detection;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;

import com.sentinelbank.threat.config.ThreatProperties;

/**
 * Calculates an employee's risk score (0-100) from the signals of the last 24 hours.
 *
 * Older signals count less (see score-half-life), so a score calms down by itself.
 * It is calculated when needed and never stored: a stored score would already be
 * wrong a minute later, and couldn't be explained.
 */
@Service
public class RiskScores {

    static final Duration SIGNAL_LIFETIME = Duration.ofHours(24);

    public record RiskScore(String employee, int score, List<RiskSignal> signals) {
    }

    private final ActivityRepository activity;
    private final ThreatProperties properties;

    public RiskScores(ActivityRepository activity, ThreatProperties properties) {
        this.activity = activity;
        this.properties = properties;
    }

    public RiskScore of(String actor) {
        Instant now = Instant.now();
        List<RiskSignal> signals = activity.signalsSince(actor, countedSince(actor));
        double total = signals.stream().mapToDouble(signal -> signal.points() * weight(signal, now)).sum();
        return new RiskScore(actor, (int) Math.min(100, Math.round(total)), signals);
    }

    /** Employees with any current risk, highest score first. */
    public List<RiskScore> all() {
        return activity.actorsWithSignalsSince(Instant.now().minus(SIGNAL_LIFETIME)).stream()
                .map(this::of)
                .filter(risk -> risk.score() > 0)
                .sorted(Comparator.comparingInt(RiskScore::score).reversed().thenComparing(RiskScore::employee))
                .toList();
    }

    /** Signals up to this moment no longer count: too old, or already reviewed by a human. */
    Instant countedSince(String actor) {
        Instant oldest = Instant.now().minus(SIGNAL_LIFETIME);
        return activity.lastReset(actor).filter(reset -> reset.isAfter(oldest)).orElse(oldest);
    }

    private double weight(RiskSignal signal, Instant now) {
        double age = Math.max(0, Duration.between(signal.occurredAt(), now).toMillis());
        return Math.pow(0.5, age / properties.scoreHalfLife().toMillis());
    }
}
