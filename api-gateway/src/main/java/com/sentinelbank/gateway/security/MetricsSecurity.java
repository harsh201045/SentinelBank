package com.sentinelbank.gateway.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.observation.ServerRequestObservationContext;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.HttpStatusServerEntryPoint;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.util.matcher.PathPatternParserServerWebExchangeMatcher;

import io.micrometer.observation.ObservationPredicate;
import reactor.core.publisher.Mono;

/** Only Prometheus may read the metrics, with a token of its own. The reactive twin of web-common's class. */
@Configuration
public class MetricsSecurity {

    @Bean
    @Order(1) // before the rules in SecurityConfig, and only for this one path
    SecurityWebFilterChain metricsFilterChain(ServerHttpSecurity http, @Value("${sentinelbank.metrics.token:}") String token) {
        return http
                .securityMatcher(new PathPatternParserServerWebExchangeMatcher("/actuator/prometheus"))
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(exchange -> exchange.anyExchange().access((user, context) -> Mono.just(new AuthorizationDecision(
                        isPrometheus(context.getExchange().getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION), token)))))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(new HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED)))
                .build();
    }

    private static boolean isPrometheus(String header, String token) {
        return header != null && !token.isBlank() && MessageDigest.isEqual(
                ("Bearer " + token).getBytes(StandardCharsets.UTF_8), header.getBytes(StandardCharsets.UTF_8));
    }

    /** Health checks and Prometheus itself come every few seconds. They would hide the real traffic. */
    @Bean
    ObservationPredicate ignoreMonitoringRequests() {
        return (name, context) -> !(context instanceof ServerRequestObservationContext request
                && request.getCarrier().getPath().value().startsWith("/actuator"));
    }
}
