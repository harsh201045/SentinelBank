package com.sentinelbank.access.change;

import java.sql.Types;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Decided role changes on their way to Keycloak. */
@Repository
public class RoleChangeRepository {

    public enum Type { GRANT, REVOKE }

    record RoleChange(long id, String employee, String role, Type type, String decidedBy) {
    }

    private static final String SELECT = "SELECT id, employee, role, type, decided_by FROM role_changes WHERE status = 'PENDING'";

    private final JdbcClient jdbc;

    public RoleChangeRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Until the transaction ends, nobody else decides about this employee's roles. */
    public void lockEmployee(String employee) {
        jdbc.sql("SELECT pg_advisory_xact_lock(1, hashtext(?))").param(employee).query((rs, i) -> true).list();
    }

    public void grant(String employee, String role, long requestId, String decidedBy) {
        insert(employee, role, Type.GRANT, requestId, null, decidedBy);
    }

    public void revoke(String employee, String role, long reviewItemId, String decidedBy) {
        insert(employee, role, Type.REVOKE, null, reviewItemId, decidedBy);
    }

    private void insert(String employee, String role, Type type, Long requestId, Long itemId, String decidedBy) {
        jdbc.sql("""
                INSERT INTO role_changes (employee, role, type, status, request_id, item_id, decided_by, created_at)
                VALUES (:employee, :role, :type, 'PENDING', :request, :item, :by, :now)""")
                .param("employee", employee).param("role", role).param("type", type.name())
                .param("request", requestId, Types.BIGINT).param("item", itemId, Types.BIGINT)
                .param("by", decidedBy).param("now", Instant.now().atOffset(ZoneOffset.UTC)).update();
    }

    /** Oldest first. */
    List<RoleChange> pending() {
        return jdbc.sql(SELECT + " ORDER BY id").query(RoleChange.class).list();
    }

    List<RoleChange> pendingOf(String employee) {
        return jdbc.sql(SELECT + " AND employee = ? ORDER BY id").param(employee).query(RoleChange.class).list();
    }

    Optional<RoleChange> findPending(long id) {
        return jdbc.sql(SELECT + " AND id = ? FOR UPDATE").param(id).query(RoleChange.class).optional();
    }

    void finish(long id, String status) {
        jdbc.sql("UPDATE role_changes SET status = ?, applied_at = ? WHERE id = ?")
                .params(status, Instant.now().atOffset(ZoneOffset.UTC), id).update();
    }
}
