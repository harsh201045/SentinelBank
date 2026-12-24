package com.sentinelbank.gateway.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import reactor.core.publisher.Mono;

/**
 * Turns away employees that threat detection has blocked.
 *
 * Checked on every request, because a token stays valid for up to 5 minutes after
 * it was issued. With this filter, a block takes effect on the very next request.
 */
public class BlockedUserFilter implements WebFilter {

    public static final String BLOCKED_ATTRIBUTE = "sentinelbank.blockedUser";

    private final BlockedUserChecker checker;
    private final JsonSecurityErrorHandler errorHandler;

    public BlockedUserFilter(BlockedUserChecker checker, JsonSecurityErrorHandler errorHandler) {
        this.checker = checker;
        this.errorHandler = errorHandler;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(Authentication::isAuthenticated)
                .flatMap(auth -> checker.isBlocked(auth.getName()))
                .defaultIfEmpty(false) // not logged in: the authorization rules decide
                .flatMap(blocked -> {
                    if (blocked) {
                        exchange.getAttributes().put(BLOCKED_ATTRIBUTE, true);
                        return errorHandler.accessSuspended(exchange);
                    }
                    return chain.filter(exchange);
                });
    }
}
