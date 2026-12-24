package com.sentinelbank.audit.chain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.audit.chain.AuditEntryRepository.ChainHead;
import com.sentinelbank.common.event.UserActivityEvent;

import tools.jackson.databind.json.JsonMapper;

/** Adds entries to the end of the chain. The only way anything gets into the audit log. */
@Service
public class AuditTrail {

    private final AuditEntryRepository entries;
    private final ChainHasher hasher;
    private final JsonMapper json;

    public AuditTrail(AuditEntryRepository entries, ChainHasher hasher, JsonMapper json) {
        this.entries = entries;
        this.hasher = hasher;
        this.json = json;
    }

    /**
     * Returns false if this event is already in the log (Kafka delivered it twice).
     *
     * The head row is locked first, so two events can never both become "entry 42",
     * even with several instances of this service running.
     */
    @Transactional
    public boolean append(UserActivityEvent event) {
        ChainHead head = entries.lockHead();
        if (entries.exists(event.eventId())) {
            return false;
        }
        AuditEntry unhashed = new AuditEntry(head.sequence() + 1, event.eventId(), event.source(),
                micros(event.timestamp()), micros(Instant.now()), event.correlationId(), event.clientIp(),
                event.actor(), event.action(), event.resourceType(), event.resourceId(), event.branch(),
                event.outcome(), json.writeValueAsString(event.details() != null ? event.details() : Map.of()),
                head.hash(), null);
        AuditEntry entry = unhashed.withHash(hasher.hash(unhashed));
        entries.insert(entry);
        entries.moveHead(entry);
        return true;
    }

    /** Drops what PostgreSQL can't store. Otherwise the entry read back would differ from the one we hashed. */
    private static Instant micros(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MICROS);
    }
}
