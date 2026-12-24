package com.sentinelbank.access.review;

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

import com.sentinelbank.access.review.AccessReview.Decision;
import com.sentinelbank.access.review.AccessReview.Item;

@Repository
class AccessReviewRepository {

    private static final String SELECT = """
            SELECT r.*, (SELECT count(*) FROM review_items i WHERE i.review_id = r.id) AS items,
                   (SELECT count(*) FROM review_items i WHERE i.review_id = r.id AND i.decision IS NULL) AS undecided
            FROM access_reviews r\s""";

    private final JdbcClient jdbc;

    AccessReviewRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean exists(String name) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM access_reviews WHERE name = ?)").param(name)
                .query(Boolean.class).single();
    }

    /** Empty if this review already exists. */
    Optional<Long> insert(String name, String startedBy, Instant startedAt, Instant dueAt) {
        return jdbc.sql("""
                INSERT INTO access_reviews (name, started_by, started_at, due_at) VALUES (?, ?, ?, ?)
                ON CONFLICT (name) DO NOTHING RETURNING id""")
                .params(name, startedBy, utc(startedAt), utc(dueAt)).query(Long.class).optional();
    }

    void insertItem(long reviewId, String employee, String role, Collection<String> branches, List<String> conflicts) {
        jdbc.sql("INSERT INTO review_items (review_id, employee, role, branches, conflicts_with) VALUES (?, ?, ?, ?, ?)")
                .params(reviewId, employee, role, String.join(",", branches), String.join(",", conflicts)).update();
    }

    /** Newest first. */
    List<AccessReview> all() {
        return jdbc.sql(SELECT + "ORDER BY r.id DESC").query(AccessReviewRepository::review).list();
    }

    Optional<AccessReview> find(long id) {
        return jdbc.sql(SELECT + "WHERE r.id = ?").param(id).query(AccessReviewRepository::review).optional();
    }

    List<Item> items(long reviewId) {
        return jdbc.sql("SELECT * FROM review_items WHERE review_id = ? ORDER BY employee, role").param(reviewId)
                .query(AccessReviewRepository::item).list();
    }

    Optional<Item> findItem(long id) {
        return jdbc.sql("SELECT * FROM review_items WHERE id = ?").param(id).query(AccessReviewRepository::item).optional();
    }

    void decide(long itemId, Decision decision, String note, String decidedBy) {
        jdbc.sql("UPDATE review_items SET decision = ?, note = ?, decided_by = ?, decided_at = ? WHERE id = ?")
                .params(decision.name(), note, decidedBy, utc(Instant.now()), itemId).update();
    }

    private static AccessReview review(ResultSet rs, int row) throws SQLException {
        return new AccessReview(rs.getLong("id"), rs.getString("name"), rs.getString("started_by"),
                instant(rs, "started_at"), instant(rs, "due_at"), rs.getInt("items"), rs.getInt("undecided"));
    }

    private static Item item(ResultSet rs, int row) throws SQLException {
        String decision = rs.getString("decision");
        return new Item(rs.getLong("id"), rs.getLong("review_id"), rs.getString("employee"), rs.getString("role"),
                list(rs.getString("branches")), list(rs.getString("conflicts_with")),
                decision != null ? Decision.valueOf(decision) : null, rs.getString("note"),
                rs.getString("decided_by"), instant(rs, "decided_at"));
    }

    private static List<String> list(String commaSeparated) {
        return commaSeparated.isEmpty() ? List.of() : List.of(commaSeparated.split(","));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value != null ? value.toInstant() : null;
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
