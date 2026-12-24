package com.sentinelbank.gateway.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import reactor.core.publisher.Mono;

/**
 * Runs inside the security chain, right after the token has been checked,
 * and remembers WHO made the request as an exchange attribute.
 *
 * The request logger (CorrelationIdFilter) runs outside the security chain,
 * so it can't see the logged-in user directly. This attribute is how it finds
 * out, so every log line says which employee did what.
 */
public class AuthenticatedUserFilter implements WebFilter {

    public static final String USER_ATTRIBUTE = "sentinelbank.authenticatedUser";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(Authentication::isAuthenticated)
                .doOnNext(auth -> exchange.getAttributes().put(USER_ATTRIBUTE, auth.getName()))
                .then(chain.filter(exchange));
    }
}
