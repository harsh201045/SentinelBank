package com.sentinelbank.gateway.ratelimit;

import java.net.InetSocketAddress;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import reactor.core.publisher.Mono;

/**
 * Decides WHO a rate limit applies to.
 *
 * Logged-in users are limited per username, so one employee running a script
 * can't slow down everyone else. If there's no user (shouldn't happen behind our
 * security rules, but just in case) we fall back to the client's IP address.
 *
 * The limits themselves (requests per second, burst size) are in application.yml.
 * Counters live in Redis, so the limit still holds if we run several gateway instances.
 */
@Configuration
public class RateLimitConfig {

    @Bean
    KeyResolver userKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .map(principal -> "user:" + principal.getName())
                .switchIfEmpty(Mono.fromSupplier(() -> {
                    InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
                    return "ip:" + (remote != null ? remote.getAddress().getHostAddress() : "unknown");
                }));
    }
}
