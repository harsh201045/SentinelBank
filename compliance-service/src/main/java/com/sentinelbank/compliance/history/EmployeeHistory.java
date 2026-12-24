package com.sentinelbank.compliance.history;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** What the events told us: when employees were active, and which roles they got the proper way. */
@Repository
public class EmployeeHistory {

    public record HeldRole(String employee, String role) {
    }

    public record RoleChange(UUID eventId, String employee, String role, String type, String decidedBy, Instant occurredAt) {
    }

    private record LastActive(String employee, Instant at) {
    }

    private final JdbcClient jdbc;

    public EmployeeHistory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void active(String employee, Instant at) {
        jdbc.sql("""
                INSERT INTO employee_activity (employee, last_active_at) VALUES (?, ?)
                ON CONFLICT (employee) DO UPDATE
                SET last_active_at = greatest(employee_activity.last_active_at, excluded.last_active_at)""")
                .params(employee, utc(at)).update();
    }

    void roleChanged(RoleChange change) {
        int added = jdbc.sql("INSERT INTO role_changes VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING")
                .params(change.eventId(), change.employee(), change.role(), change.type(), change.decidedBy(),
                        utc(change.occurredAt())).update();
        if (added == 0) {
            return; // delivered twice
        }
        if (change.type().equals("GRANTED")) {
            know(List.of(new HeldRole(change.employee(), change.role())), change.occurredAt());
        } else {
            jdbc.sql("DELETE FROM known_roles WHERE employee = ? AND role = ? AND since <= ?")
                    .params(change.employee(), change.role(), utc(change.occurredAt())).update();
        }
    }

    public void know(Collection<HeldRole> roles, Instant since) {
        for (HeldRole held : roles) {
            jdbc.sql("""
                    INSERT INTO known_roles (employee, role, since) VALUES (?, ?, ?)
                    ON CONFLICT (employee, role) DO UPDATE SET since = greatest(known_roles.since, excluded.since)""")
                    .params(held.employee(), held.role(), utc(since)).update();
        }
    }

    /**
     * Forgets roles the employee no longer has. Otherwise a role that was taken away directly in Keycloak
     * could be given back there later without anyone noticing.
     */
    public void forgetRolesNotIn(Set<HeldRole> current, Instant snapshotTime) {
        Set<HeldRole> gone = new HashSet<>(knownRoles());
        gone.removeAll(current);
        for (HeldRole held : gone) {
            // Not roles granted after the snapshot was taken
            jdbc.sql("DELETE FROM known_roles WHERE employee = ? AND role = ? AND since < ?")
                    .params(held.employee(), held.role(), utc(snapshotTime)).update();
        }
    }

    public Set<HeldRole> knownRoles() {
        return new HashSet<>(jdbc.sql("SELECT employee, role FROM known_roles").query(HeldRole.class).list());
    }

    public Map<String, Instant> lastActive() {
        return jdbc.sql("SELECT employee, last_active_at FROM employee_activity")
                .query((rs, i) -> new LastActive(rs.getString("employee"), instant(rs, "last_active_at"))).stream()
                .collect(Collectors.toMap(LastActive::employee, LastActive::at));
    }

    public Instant monitoringSince() {
        return jdbc.sql("SELECT started_at FROM monitoring").query((rs, i) -> instant(rs, "started_at")).single();
    }

    public List<RoleChange> roleChanges(Instant from, Instant to) {
        return jdbc.sql("SELECT * FROM role_changes WHERE occurred_at >= ? AND occurred_at < ? ORDER BY occurred_at")
                .params(utc(from), utc(to))
                .query((rs, i) -> new RoleChange(rs.getObject("event_id", UUID.class), rs.getString("employee"),
                        rs.getString("role"), rs.getString("type"), rs.getString("decided_by"), instant(rs, "occurred_at")))
                .list();
    }

    public static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    public static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value != null ? value.toInstant() : null;
    }
}
