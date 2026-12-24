package com.sentinelbank.threat.incident;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.ThreatAlert;
import com.sentinelbank.common.messaging.Outbox;
import com.sentinelbank.threat.blocklist.BlocklistService;
import com.sentinelbank.threat.config.ActivityPublisher;
import com.sentinelbank.threat.config.ThreatProperties;
import com.sentinelbank.threat.detection.ActivityRepository;
import com.sentinelbank.threat.detection.RiskScores.RiskScore;
import com.sentinelbank.threat.incident.Incident.Severity;
import com.sentinelbank.threat.incident.Incident.Status;
import com.sentinelbank.threat.incident.Incident.Verdict;
import com.sentinelbank.threat.incident.ThreatExceptions.ConflictException;
import com.sentinelbank.threat.incident.ThreatExceptions.NotFoundException;
import com.sentinelbank.threat.incident.ThreatExceptions.OwnCaseException;

import io.micrometer.core.instrument.Metrics;

/** Opens incidents, blocks employees, and lets analysts decide what really happened. */
@Service
public class IncidentService {

    private final IncidentRepository incidents;
    private final ActivityRepository activity;
    private final BlocklistService blocklist;
    private final ActivityPublisher publisher;
    private final Outbox outbox;
    private final ThreatProperties properties;

    public IncidentService(IncidentRepository incidents, ActivityRepository activity, BlocklistService blocklist,
                           ActivityPublisher publisher, Outbox outbox, ThreatProperties properties) {
        this.incidents = incidents;
        this.activity = activity;
        this.blocklist = blocklist;
        this.publisher = publisher;
        this.outbox = outbox;
        this.properties = properties;
        for (Severity severity : Severity.values()) { // from 0, see ThreatDetector
            Metrics.counter("sentinelbank.incidents", "severity", severity.name());
        }
    }

    /** Called with the employee already locked. Returns the open incident's ID, if there is one. */
    @Transactional
    public Optional<Long> onRiskIncreased(RiskScore risk) {
        boolean critical = risk.score() > properties.blockThreshold();
        Optional<Incident> open = incidents.findOpen(risk.employee());
        if (open.isEmpty() && risk.score() < properties.incidentThreshold()) {
            return Optional.empty();
        }
        if (critical) {
            blocklist.block(risk.employee(), ActivityPublisher.SYSTEM, "Risk score reached " + risk.score());
        }

        if (open.isEmpty()) {
            Severity severity = critical ? Severity.CRITICAL : Severity.HIGH;
            long id = incidents.open(risk.employee(), severity, risk.score());
            alert(id, severity, risk);
            return Optional.of(id);
        }
        Incident incident = open.get();
        // Severity never goes back down while the incident is open
        Severity severity = critical ? Severity.CRITICAL : incident.severity();
        incidents.update(incident.id(), severity, Math.max(incident.peakScore(), risk.score()));
        if (severity != incident.severity()) {
            alert(incident.id(), severity, risk);
        }
        return Optional.of(incident.id());
    }

    /**
     * An analyst's decision. Either way the score starts again from zero, because a human has now looked at it.
     * FALSE_POSITIVE also lifts the block. CONFIRMED_THREAT makes sure the employee is blocked.
     */
    @Transactional
    public Incident resolve(long id, Verdict verdict, String note, String analyst) {
        String employee = incidents.find(id).orElseThrow(NotFoundException::new).employee();
        requireNotSelf(employee, analyst);
        activity.lockEmployee(employee);
        // Read again: another analyst may have decided while we waited for the lock
        if (incidents.find(id).orElseThrow(NotFoundException::new).status() != Status.OPEN) {
            throw new ConflictException("Incident " + id + " is already resolved");
        }

        incidents.resolve(id, verdict, note, analyst);
        activity.reset(employee);
        publisher.success(analyst, "INCIDENT_RESOLVED", "incident", Long.toString(id),
                Map.of("employee", employee, "verdict", verdict.name(), "note", note));
        switch (verdict) {
            case FALSE_POSITIVE -> blocklist.unblock(employee, analyst, "Incident " + id + " was a false positive");
            case CONFIRMED_THREAT -> blocklist.block(employee, analyst, "Incident " + id + " was confirmed");
        }
        return incidents.find(id).orElseThrow();
    }

    /** Block someone without waiting for the rules, e.g. after a phone call from their manager. */
    @Transactional
    public void block(String employee, String reason, String analyst) {
        requireNotSelf(employee, analyst);
        if (!blocklist.block(employee, analyst, reason)) {
            throw new ConflictException(employee + " is already blocked");
        }
    }

    @Transactional
    public void unblock(String employee, String reason, String analyst) {
        requireNotSelf(employee, analyst);
        activity.lockEmployee(employee);
        incidents.findOpen(employee).ifPresent(open -> {
            throw new ConflictException("Resolve incident " + open.id() + " first");
        });
        if (!blocklist.unblock(employee, analyst, reason)) {
            throw new NotFoundException();
        }
        activity.reset(employee);
    }

    /** Four eyes: security staff are employees too, and must not clear (or frame) themselves. */
    private static void requireNotSelf(String employee, String analyst) {
        if (employee.equals(analyst)) {
            throw new OwnCaseException();
        }
    }

    private void alert(long incidentId, Severity severity, RiskScore risk) {
        Metrics.counter("sentinelbank.incidents", "severity", severity.name()).increment();
        outbox.save(KafkaTopics.THREAT_ALERTS, risk.employee(), new ThreatAlert(UUID.randomUUID(), incidentId,
                Instant.now(), risk.employee(), severity.name(), risk.score(), blocklist.isBlocked(risk.employee()),
                risk.signals().stream().map(s -> new ThreatAlert.Reason(s.rule(), s.points(), s.description(),
                        s.occurredAt())).toList()));
    }
}
