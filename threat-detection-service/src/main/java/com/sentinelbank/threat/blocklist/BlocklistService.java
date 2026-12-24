package com.sentinelbank.threat.blocklist;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.common.security.Blocklist;
import com.sentinelbank.threat.config.ActivityPublisher;

/**
 * Who is blocked. PostgreSQL holds the truth, Redis a copy that the gateway can read on every request.
 *
 * Every change updates Redis right away. If that fails (or Redis lost its data),
 * the regular sync repairs the copy within seconds.
 */
@Service
public class BlocklistService {

    private static final Logger log = LoggerFactory.getLogger(BlocklistService.class);

    public record BlockedUser(String employee, String blockedBy, String reason, Instant blockedAt) {
    }

    private final JdbcClient jdbc;
    private final StringRedisTemplate redis;
    private final ActivityPublisher publisher;

    public BlocklistService(JdbcClient jdbc, StringRedisTemplate redis, ActivityPublisher publisher) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.publisher = publisher;
    }

    /** Returns false if the employee was already blocked. */
    @Transactional
    public boolean block(String actor, String blockedBy, String reason) {
        lock();
        boolean added = jdbc.sql("""
                INSERT INTO blocked_users (actor, blocked_by, reason, blocked_at) VALUES (?, ?, ?, ?)
                ON CONFLICT (actor) DO NOTHING""")
                .params(actor, blockedBy, reason, Instant.now().atOffset(ZoneOffset.UTC)).update() == 1;
        if (added) {
            publisher.success(blockedBy, "USER_BLOCKED", "employee", actor, Map.of("reason", reason));
            updateRedis(() -> redis.opsForSet().add(Blocklist.REDIS_KEY, actor));
        }
        return added;
    }

    /** Returns false if the employee wasn't blocked. */
    @Transactional
    public boolean unblock(String actor, String unblockedBy, String reason) {
        lock();
        boolean removed = jdbc.sql("DELETE FROM blocked_users WHERE actor = ?").param(actor).update() == 1;
        if (removed) {
            publisher.success(unblockedBy, "USER_UNBLOCKED", "employee", actor, Map.of("reason", reason));
            updateRedis(() -> redis.opsForSet().remove(Blocklist.REDIS_KEY, actor));
        }
        return removed;
    }

    public boolean isBlocked(String actor) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM blocked_users WHERE actor = ?)")
                .param(actor).query(Boolean.class).single();
    }

    public List<BlockedUser> all() {
        return jdbc.sql("SELECT * FROM blocked_users ORDER BY blocked_at DESC")
                .query((rs, i) -> new BlockedUser(rs.getString("actor"), rs.getString("blocked_by"),
                        rs.getString("reason"), rs.getObject("blocked_at", OffsetDateTime.class).toInstant())).list();
    }

    /** Makes the copy in Redis equal to the table. Also runs right after the start. */
    @Scheduled(fixedDelayString = "${sentinelbank.threats.blocklist-sync-interval}")
    @Transactional
    public void syncRedis() {
        lock();
        Set<String> expected = new HashSet<>(jdbc.sql("SELECT actor FROM blocked_users").query(String.class).list());
        updateRedis(() -> {
            Set<String> actual = redis.opsForSet().members(Blocklist.REDIS_KEY);
            Set<String> missing = difference(expected, actual);
            Set<String> outdated = difference(actual, expected);
            if (!missing.isEmpty()) {
                redis.opsForSet().add(Blocklist.REDIS_KEY, missing.toArray(String[]::new));
            }
            if (!outdated.isEmpty()) {
                redis.opsForSet().remove(Blocklist.REDIS_KEY, outdated.toArray());
            }
            if (!missing.isEmpty() || !outdated.isEmpty()) {
                log.warn("Repaired the blocklist in Redis: {} added, {} removed", missing.size(), outdated.size());
            }
        });
    }

    /** One change at a time, or the sync could overwrite a block made at the same moment. Held until the transaction ends. */
    private void lock() {
        jdbc.sql("SELECT pg_advisory_xact_lock(2, 0)").query((rs, i) -> true).list();
    }

    private static void updateRedis(Runnable update) {
        try {
            update.run();
        } catch (DataAccessException e) {
            log.error("Can't update the blocklist in Redis, the next sync will: {}", e.toString());
        }
    }

    private static Set<String> difference(Set<String> all, Set<String> without) {
        Set<String> result = new HashSet<>(all);
        result.removeAll(without);
        return result;
    }
}
