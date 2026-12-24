package com.sentinelbank.compliance.check;

import static com.sentinelbank.compliance.history.EmployeeHistory.instant;
import static com.sentinelbank.compliance.history.EmployeeHistory.utc;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Metrics;

@Repository
public class ViolationRepository {

    /** Any fixed number works, as long as nothing else in this database uses it as an advisory lock. */
    private static final long CHECK_LOCK = 4_201_002L;

    private final JdbcClient jdbc;

    public ViolationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
        for (String severity : List.of("HIGH", "MEDIUM")) {
            Gauge.builder("sentinelbank.compliance.violations.open", jdbc, db -> db
                            .sql("SELECT count(*) FROM violations WHERE resolved_at IS NULL AND severity = ?")
                            .param(severity).query(Long.class).single())
                    .tag("severity", severity).register(Metrics.globalRegistry);
        }
        // Unix time. Prometheus warns if it gets too old: a check that silently stopped looks like "no problems"
        Gauge.builder("sentinelbank.compliance.last.check", jdbc, db -> db
                        .sql("SELECT coalesce(extract(epoch FROM max(finished_at)), 0) FROM check_runs")
                        .query(Double.class).single())
                .baseUnit("seconds").register(Metrics.globalRegistry);
    }

    /** Released automatically when the transaction ends. */
    boolean tryLock() {
        return jdbc.sql("SELECT pg_try_advisory_xact_lock(?)").param(CHECK_LOCK).query(Boolean.class).single();
    }

    long insert(Finding finding, Instant now) {
        return jdbc.sql("""
                INSERT INTO violations (rule, severity, employee, subject, description, found_at)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(finding.rule().name(), finding.rule().severity(), finding.employee(), finding.subject(),
                        finding.description(), utc(now)).query(Long.class).single();
    }

    void updateDescription(long id, String description) {
        jdbc.sql("UPDATE violations SET description = ? WHERE id = ?").params(description, id).update();
    }

    void resolve(long id, Instant now) {
        jdbc.sql("UPDATE violations SET resolved_at = ? WHERE id = ?").params(utc(now), id).update();
    }

    public List<Violation> open() {
        return jdbc.sql("SELECT * FROM violations WHERE resolved_at IS NULL ORDER BY severity, employee, id")
                .query(ViolationRepository::violation).list();
    }

    public List<Violation> foundBetween(Instant from, Instant to) {
        return jdbc.sql("SELECT * FROM violations WHERE found_at >= ? AND found_at < ? ORDER BY found_at, id")
                .params(utc(from), utc(to)).query(ViolationRepository::violation).list();
    }

    /** Newest first. open and employee are optional filters. */
    public List<Violation> search(Boolean open, String employee, int page, int size) {
        return jdbc.sql("""
                SELECT * FROM violations
                WHERE (CAST(:open AS boolean) IS NULL OR (resolved_at IS NULL) = CAST(:open AS boolean))
                  AND (CAST(:employee AS text) IS NULL OR employee = CAST(:employee AS text))
                ORDER BY id DESC LIMIT :size OFFSET :offset""")
                .param("open", open).param("employee", employee).param("size", size).param("offset", (long) page * size)
                .query(ViolationRepository::violation).list();
    }

    CheckRun insertRun(String startedBy, Instant now, int employees, int added, int resolved, int open) {
        return jdbc.sql("""
                INSERT INTO check_runs (started_by, finished_at, employees_checked, new_violations, resolved, open_violations)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING *""")
                .params(startedBy, utc(now), employees, added, resolved, open).query(ViolationRepository::run).single();
    }

    boolean everRan() {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM check_runs)").query(Boolean.class).single();
    }

    public List<CheckRun> runsBetween(Instant from, Instant to) {
        return jdbc.sql("SELECT * FROM check_runs WHERE finished_at >= ? AND finished_at < ? ORDER BY id")
                .params(utc(from), utc(to)).query(ViolationRepository::run).list();
    }

    public List<CheckRun> latestRuns(int limit) {
        return jdbc.sql("SELECT * FROM check_runs ORDER BY id DESC LIMIT ?").param(limit)
                .query(ViolationRepository::run).list();
    }

    private static Violation violation(ResultSet rs, int row) throws SQLException {
        return new Violation(rs.getLong("id"), Rule.valueOf(rs.getString("rule")), rs.getString("severity"),
                rs.getString("employee"), rs.getString("subject"), rs.getString("description"),
                instant(rs, "found_at"), instant(rs, "resolved_at"));
    }

    private static CheckRun run(ResultSet rs, int row) throws SQLException {
        return new CheckRun(rs.getLong("id"), rs.getString("started_by"), instant(rs, "finished_at"),
                rs.getInt("employees_checked"), rs.getInt("new_violations"), rs.getInt("resolved"),
                rs.getInt("open_violations"));
    }
}
