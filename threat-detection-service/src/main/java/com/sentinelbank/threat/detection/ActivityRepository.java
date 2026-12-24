package com.sentinelbank.threat.detection;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.sentinelbank.common.event.UserActivityEvent;

/** Recent activity and the signals found in it. */
@Repository
public class ActivityRepository {

    /** First part of the advisory lock key, so employee locks can't collide with other locks. */
    private static final int EMPLOYEE_LOCK = 1;

    public record DailyVolume(int activeDays, double averageRecords) {
    }

    private final JdbcClient jdbc;

    public ActivityRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Until the transaction ends, nobody else changes this employee's risk: an event being
     * processed and an analyst closing the incident at the same moment wait for each other.
     */
    public void lockEmployee(String actor) {
        jdbc.sql("SELECT pg_advisory_xact_lock(?, hashtext(?))").params(EMPLOYEE_LOCK, actor)
                .query((rs, i) -> true).list();
    }

    /** False if this event was already saved (Kafka delivered it twice). */
    boolean save(UserActivityEvent e, int recordCount, boolean vip) {
        return jdbc.sql("""
                INSERT INTO activity_observations (event_id, actor, action, outcome, resource_type, resource_id,
                    client_ip, record_count, vip, occurred_at)
                VALUES (:id, :actor, :action, :outcome, :type, :resource, :ip, :records, :vip, :at)
                ON CONFLICT (event_id) DO NOTHING""")
                .param("id", e.eventId()).param("actor", e.actor()).param("action", e.action())
                .param("outcome", e.outcome()).param("type", e.resourceType()).param("resource", e.resourceId())
                .param("ip", e.clientIp()).param("records", recordCount).param("vip", vip)
                .param("at", utc(e.timestamp())).update() == 1;
    }

    // ------------------------------------------------------------ questions the rules ask

    int recordsViewed(String actor, Instant after, Instant until) {
        return jdbc.sql("""
                SELECT coalesce(sum(record_count), 0) FROM activity_observations
                WHERE actor = ? AND occurred_at > ? AND occurred_at <= ?""")
                .params(actor, utc(after), utc(until)).query(Integer.class).single();
    }

    int count(String actor, String action, Instant after, Instant until) {
        return jdbc.sql("""
                SELECT count(*) FROM activity_observations
                WHERE actor = ? AND action = ? AND occurred_at > ? AND occurred_at <= ?""")
                .params(actor, action, utc(after), utc(until)).query(Integer.class).single();
    }

    int distinctVipCustomers(String actor, Instant after, Instant until) {
        return jdbc.sql("""
                SELECT count(DISTINCT resource_id) FROM activity_observations
                WHERE actor = ? AND vip AND resource_type = 'customer' AND occurred_at > ? AND occurred_at <= ?""")
                .params(actor, utc(after), utc(until)).query(Integer.class).single();
    }

    /** On how many different days was this employee active before this moment? */
    int activeDaysBefore(String actor, Instant before, ZoneId zone) {
        return jdbc.sql("""
                SELECT count(DISTINCT (occurred_at AT TIME ZONE ?)::date) FROM activity_observations
                WHERE actor = ? AND occurred_at < ?""")
                .params(zone.getId(), actor, utc(before)).query(Integer.class).single();
    }

    boolean ipSeenBefore(String actor, String ip, UUID exceptEvent) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM activity_observations
                WHERE actor = ? AND client_ip = ? AND event_id <> ?)""")
                .params(actor, ip, exceptEvent).query(Boolean.class).single();
    }

    /** Records viewed per day, averaged over the days before "today" on which any were viewed. */
    DailyVolume usualDailyVolume(String actor, ZonedDateTime startOfToday) {
        return jdbc.sql("""
                SELECT count(*) AS days, coalesce(avg(total), 0) AS average FROM (
                    SELECT sum(record_count) AS total FROM activity_observations
                    WHERE actor = ? AND occurred_at < ? AND record_count > 0
                    GROUP BY (occurred_at AT TIME ZONE ?)::date) AS daily""")
                .params(actor, utc(startOfToday.toInstant()), startOfToday.getZone().getId())
                .query((rs, i) -> new DailyVolume(rs.getInt("days"), rs.getDouble("average"))).single();
    }

    // ------------------------------------------------------------ signals

    boolean firedSince(String actor, Rule rule, Instant after) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM risk_signals WHERE actor = ? AND rule = ? AND occurred_at > ?)")
                .params(actor, rule.name(), utc(after)).query(Boolean.class).single();
    }

    void saveSignal(UUID eventId, String actor, RiskSignal signal) {
        jdbc.sql("""
                INSERT INTO risk_signals (event_id, actor, rule, points, description, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?)""")
                .params(eventId, actor, signal.rule(), signal.points(), signal.description(), utc(signal.occurredAt()))
                .update();
    }

    /** Oldest first. */
    List<RiskSignal> signalsSince(String actor, Instant after) {
        return jdbc.sql("SELECT * FROM risk_signals WHERE actor = ? AND occurred_at > ? ORDER BY occurred_at, id")
                .params(actor, utc(after)).query(ActivityRepository::signal).list();
    }

    public List<RiskSignal> signalsOfIncident(long incidentId) {
        return jdbc.sql("SELECT * FROM risk_signals WHERE incident_id = ? ORDER BY occurred_at, id")
                .param(incidentId).query(ActivityRepository::signal).list();
    }

    /** Links the signals behind the current score to the incident, as its evidence. */
    void attachSignals(long incidentId, String actor, Instant after) {
        jdbc.sql("""
                UPDATE risk_signals SET incident_id = ?
                WHERE actor = ? AND occurred_at > ? AND incident_id IS NULL""")
                .params(incidentId, actor, utc(after)).update();
    }

    List<String> actorsWithSignalsSince(Instant after) {
        return jdbc.sql("SELECT DISTINCT actor FROM risk_signals WHERE occurred_at > ?")
                .param(utc(after)).query(String.class).list();
    }

    // ------------------------------------------------------------ reset after a human review

    Optional<Instant> lastReset(String actor) {
        return jdbc.sql("SELECT reset_at FROM risk_resets WHERE actor = ?").param(actor)
                .query((rs, i) -> rs.getObject("reset_at", OffsetDateTime.class).toInstant()).optional();
    }

    public void reset(String actor) {
        jdbc.sql("""
                INSERT INTO risk_resets (actor, reset_at) VALUES (?, ?)
                ON CONFLICT (actor) DO UPDATE SET reset_at = excluded.reset_at""")
                .params(actor, utc(Instant.now())).update();
    }

    int deleteObservationsOlderThan(Duration age) {
        return jdbc.sql("DELETE FROM activity_observations WHERE occurred_at < ?")
                .param(utc(Instant.now().minus(age))).update();
    }

    private static RiskSignal signal(ResultSet rs, int row) throws SQLException {
        return new RiskSignal(rs.getString("rule"), rs.getInt("points"), rs.getString("description"),
                rs.getObject("occurred_at", OffsetDateTime.class).toInstant());
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
