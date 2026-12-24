package com.sentinelbank.access.request;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.sentinelbank.access.request.AccessRequest.Status;

@Repository
class AccessRequestRepository {

    private static final String SELECT = """
            SELECT r.*, EXISTS (SELECT 1 FROM role_changes c WHERE c.request_id = r.id AND c.status = 'DONE') AS active
            FROM access_requests r\s""";

    private final JdbcClient jdbc;

    AccessRequestRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    long insert(String employee, String role, String reason, Collection<String> branches) {
        return jdbc.sql("""
                INSERT INTO access_requests (employee, role, reason, branches, status, requested_at)
                VALUES (?, ?, ?, ?, 'PENDING', ?) RETURNING id""")
                .params(employee, role, reason, String.join(",", branches), now()).query(Long.class).single();
    }

    boolean hasPending(String employee, String role) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM access_requests WHERE employee = ? AND role = ? AND status = 'PENDING')")
                .params(employee, role).query(Boolean.class).single();
    }

    Optional<AccessRequest> find(long id) {
        return jdbc.sql(SELECT + "WHERE r.id = ?").param(id).query(AccessRequestRepository::map).optional();
    }

    /** Newest first. */
    List<AccessRequest> ofEmployee(String employee) {
        return jdbc.sql(SELECT + "WHERE r.employee = ? ORDER BY r.id DESC LIMIT 100").param(employee)
                .query(AccessRequestRepository::map).list();
    }

    /** Oldest first: whoever has waited longest comes first. */
    List<AccessRequest> pending() {
        return jdbc.sql(SELECT + "WHERE r.status = 'PENDING' ORDER BY r.id").query(AccessRequestRepository::map).list();
    }

    void decide(long id, Status status, String decidedBy, String note) {
        jdbc.sql("UPDATE access_requests SET status = ?, decided_by = ?, decision_note = ?, decided_at = ? WHERE id = ?")
                .params(status.name(), decidedBy, note, now(), id).update();
    }

    private static OffsetDateTime now() {
        return Instant.now().atOffset(ZoneOffset.UTC);
    }

    private static AccessRequest map(ResultSet rs, int row) throws SQLException {
        String branches = rs.getString("branches");
        OffsetDateTime decidedAt = rs.getObject("decided_at", OffsetDateTime.class);
        return new AccessRequest(rs.getLong("id"), rs.getString("employee"), rs.getString("role"),
                rs.getString("reason"), branches.isEmpty() ? List.of() : List.of(branches.split(",")),
                Status.valueOf(rs.getString("status")), rs.getObject("requested_at", OffsetDateTime.class).toInstant(),
                rs.getString("decided_by"), rs.getString("decision_note"),
                decidedAt != null ? decidedAt.toInstant() : null, rs.getBoolean("active"));
    }
}
