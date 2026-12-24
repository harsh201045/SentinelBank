package com.sentinelbank.common.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import io.micrometer.observation.ObservationPredicate;

/**
 * Only Prometheus may read the metrics, with a token of its own: they show how many incidents there
 * are and which rules fire. Prometheus isn't an employee, so it has no Keycloak login.
 */
@Configuration(proxyBeanMethods = false)
public class MetricsSecurity {

    @Bean
    @Order(1) // before the service's own rules, and only for this one path
    SecurityFilterChain metricsFilterChain(HttpSecurity http, @Value("${sentinelbank.metrics.token:}") String token)
            throws Exception {
        return http
                .securityMatcher("/actuator/prometheus")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().access((user, context) -> new AuthorizationDecision(
                        isPrometheus(context.getRequest().getHeader(HttpHeaders.AUTHORIZATION), token))))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .build();
    }

    static boolean isPrometheus(String header, String token) {
        // MessageDigest.isEqual takes the same time however many characters are right, so nobody can guess step by step
        return header != null && !token.isBlank() && MessageDigest.isEqual(
                ("Bearer " + token).getBytes(StandardCharsets.UTF_8), header.getBytes(StandardCharsets.UTF_8));
    }

    /** Health checks and Prometheus itself come every few seconds. They would hide the real traffic. */
    @Bean
    ObservationPredicate ignoreMonitoringRequests() {
        return (name, context) -> !(context instanceof ServerRequestObservationContext request
                && request.getCarrier().getRequestURI().startsWith("/actuator"));
    }
}
