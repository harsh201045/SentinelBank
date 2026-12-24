package com.sentinelbank.gateway.security;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;

import com.sentinelbank.common.security.Blocklist;

import reactor.core.publisher.Mono;

/**
 * Asks Redis whether threat detection has blocked an employee.
 *
 * If Redis doesn't answer, we use what we last knew: employees this gateway has
 * already seen blocked stay blocked, everyone else can work. Refusing everyone
 * would turn a Redis outage into a full stop of the bank.
 */
@Component
public class BlockedUserChecker {

    private static final Logger log = LoggerFactory.getLogger(BlockedUserChecker.class);
    private static final Duration TIMEOUT = Duration.ofMillis(500);

    private final ReactiveStringRedisTemplate redis;
    private final Set<String> lastKnownBlocked = ConcurrentHashMap.newKeySet();

    public BlockedUserChecker(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    public Mono<Boolean> isBlocked(String username) {
        return redis.opsForSet().isMember(Blocklist.REDIS_KEY, username)
                .timeout(TIMEOUT)
                .doOnNext(blocked -> {
                    if (blocked) {
                        lastKnownBlocked.add(username);
                    } else {
                        lastKnownBlocked.remove(username);
                    }
                })
                .onErrorResume(e -> {
                    log.error("Blocklist check failed, using the last known state: {}", e.toString());
                    return Mono.just(lastKnownBlocked.contains(username));
                });
    }
}
