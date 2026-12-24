package com.sentinelbank.audit.chain;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Insert and read only. There is deliberately no update or delete method. */
@Repository
public class AuditEntryRepository {

    /** Sequence and hash of the last entry. */
    public record ChainHead(long sequence, String hash) {
    }

    /** Search filters. Null means "any". */
    public record AuditFilter(String actor, String action, String outcome, String resourceId, String branch,
                              String correlationId, Instant from, Instant to) {
    }

    private final JdbcClient jdbc;

    public AuditEntryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Reads the head and locks it until the transaction ends: the next append waits here. */
    ChainHead lockHead() {
        return head("SELECT sequence, hash FROM audit_chain_head WHERE id = 1 FOR UPDATE");
    }

    ChainHead head() {
        return head("SELECT sequence, hash FROM audit_chain_head WHERE id = 1");
    }

    private ChainHead head(String sql) {
        return jdbc.sql(sql).query((rs, i) -> new ChainHead(rs.getLong("sequence"), rs.getString("hash"))).single();
    }

    void moveHead(AuditEntry last) {
        jdbc.sql("UPDATE audit_chain_head SET sequence = ?, hash = ? WHERE id = 1")
                .params(last.sequence(), last.hash()).update();
    }

    boolean exists(UUID eventId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM audit_entries WHERE event_id = ?)")
                .param(eventId).query(Boolean.class).single();
    }

    void insert(AuditEntry e) {
        jdbc.sql("""
                INSERT INTO audit_entries (sequence, event_id, source, occurred_at, recorded_at, correlation_id,
                    client_ip, actor, action, resource_type, resource_id, branch, outcome, details, previous_hash, hash)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(Arrays.asList(e.sequence(), e.eventId(), e.source(), utc(e.occurredAt()), utc(e.recordedAt()),
                        e.correlationId(), e.clientIp(), e.actor(), e.action(), e.resourceType(), e.resourceId(),
                        e.branch(), e.outcome(), e.details(), e.previousHash(), e.hash()))
                .update();
    }

    /** The next entries of the chain, in order. */
    List<AuditEntry> findAfter(long sequence, int limit) {
        return jdbc.sql("SELECT * FROM audit_entries WHERE sequence > ? ORDER BY sequence LIMIT ?")
                .params(sequence, limit).query(AuditEntryRepository::map).list();
    }

    public Optional<AuditEntry> findBySequence(long sequence) {
        return jdbc.sql("SELECT * FROM audit_entries WHERE sequence = ?")
                .param(sequence).query(AuditEntryRepository::map).optional();
    }

    /** Newest first. */
    public List<AuditEntry> search(AuditFilter filter, int limit, long offset) {
        Where where = where(filter);
        return jdbc.sql("SELECT * FROM audit_entries" + where.sql() + " ORDER BY sequence DESC LIMIT :limit OFFSET :offset")
                .params(where.params()).param("limit", limit).param("offset", offset)
                .query(AuditEntryRepository::map).list();
    }

    public long count(AuditFilter filter) {
        Where where = where(filter);
        return jdbc.sql("SELECT count(*) FROM audit_entries" + where.sql())
                .params(where.params()).query(Long.class).single();
    }

    private record Where(String sql, Map<String, Object> params) {
    }

    /** Only the fixed text below goes into the SQL. Values from the user are always bound as parameters. */
    private static Where where(AuditFilter f) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> params = new HashMap<>();
        add(conditions, params, "actor = :actor", "actor", f.actor());
        add(conditions, params, "action = :action", "action", f.action());
        add(conditions, params, "outcome = :outcome", "outcome", f.outcome());
        add(conditions, params, "resource_id = :resourceId", "resourceId", f.resourceId());
        add(conditions, params, "branch = :branch", "branch", f.branch());
        add(conditions, params, "correlation_id = :correlationId", "correlationId", f.correlationId());
        add(conditions, params, "occurred_at >= :from", "from", f.from() != null ? utc(f.from()) : null);
        add(conditions, params, "occurred_at < :to", "to", f.to() != null ? utc(f.to()) : null);
        return new Where(conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions), params);
    }

    private static void add(List<String> conditions, Map<String, Object> params, String condition, String name,
                            Object value) {
        if (value != null) {
            conditions.add(condition);
            params.put(name, value);
        }
    }

    private static AuditEntry map(ResultSet rs, int row) throws SQLException {
        return new AuditEntry(
                rs.getLong("sequence"),
                rs.getObject("event_id", UUID.class),
                rs.getString("source"),
                rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                rs.getObject("recorded_at", OffsetDateTime.class).toInstant(),
                rs.getString("correlation_id"),
                rs.getString("client_ip"),
                rs.getString("actor"),
                rs.getString("action"),
                rs.getString("resource_type"),
                rs.getString("resource_id"),
                rs.getString("branch"),
                rs.getString("outcome"),
                rs.getString("details"),
                rs.getString("previous_hash"),
                rs.getString("hash"));
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
