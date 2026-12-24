package com.sentinelbank.threat.incident;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.sentinelbank.threat.incident.Incident.Severity;
import com.sentinelbank.threat.incident.Incident.Status;
import com.sentinelbank.threat.incident.Incident.Verdict;

@Repository
public class IncidentRepository {

    private static final String MATCHES = " WHERE (:status::text IS NULL OR status = :status)"
            + " AND (:employee::text IS NULL OR actor = :employee)";

    private final JdbcClient jdbc;

    public IncidentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Incident> findOpen(String actor) {
        return jdbc.sql("SELECT * FROM incidents WHERE actor = ? AND status = 'OPEN'")
                .param(actor).query(IncidentRepository::map).optional();
    }

    public Optional<Incident> find(long id) {
        return jdbc.sql("SELECT * FROM incidents WHERE id = ?").param(id).query(IncidentRepository::map).optional();
    }

    /** Newest first. Null filters mean "any". */
    public List<Incident> search(Status status, String employee, int limit, long offset) {
        return jdbc.sql("SELECT * FROM incidents" + MATCHES + " ORDER BY id DESC LIMIT :limit OFFSET :offset")
                .param("status", status != null ? status.name() : null).param("employee", employee)
                .param("limit", limit).param("offset", offset).query(IncidentRepository::map).list();
    }

    public long count(Status status, String employee) {
        return jdbc.sql("SELECT count(*) FROM incidents" + MATCHES)
                .param("status", status != null ? status.name() : null).param("employee", employee)
                .query(Long.class).single();
    }

    long open(String actor, Severity severity, int score) {
        return jdbc.sql("""
                INSERT INTO incidents (actor, status, severity, peak_score, opened_at, updated_at)
                VALUES (:actor, 'OPEN', :severity, :score, :now, :now) RETURNING id""")
                .param("actor", actor).param("severity", severity.name()).param("score", score).param("now", now())
                .query(Long.class).single();
    }

    void update(long id, Severity severity, int peakScore) {
        jdbc.sql("UPDATE incidents SET severity = ?, peak_score = ?, updated_at = ? WHERE id = ?")
                .params(severity.name(), peakScore, now(), id).update();
    }

    void resolve(long id, Verdict verdict, String note, String resolvedBy) {
        jdbc.sql("""
                UPDATE incidents SET status = 'RESOLVED', verdict = :verdict, note = :note, resolved_by = :by,
                    resolved_at = :now, updated_at = :now WHERE id = :id""")
                .param("verdict", verdict.name()).param("note", note).param("by", resolvedBy).param("now", now())
                .param("id", id).update();
    }

    private static OffsetDateTime now() {
        return Instant.now().atOffset(ZoneOffset.UTC);
    }

    private static Incident map(ResultSet rs, int row) throws SQLException {
        String verdict = rs.getString("verdict");
        return new Incident(rs.getLong("id"), rs.getString("actor"), Status.valueOf(rs.getString("status")),
                Severity.valueOf(rs.getString("severity")), rs.getInt("peak_score"), instant(rs, "opened_at"),
                instant(rs, "updated_at"), verdict != null ? Verdict.valueOf(verdict) : null, rs.getString("note"),
                rs.getString("resolved_by"), instant(rs, "resolved_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value != null ? value.toInstant() : null;
    }
}
