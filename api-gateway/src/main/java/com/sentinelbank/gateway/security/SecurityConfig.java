package com.sentinelbank.gateway.security;

import static com.sentinelbank.common.security.Roles.ADMIN;
import static com.sentinelbank.common.security.Roles.AUDITOR;
import static com.sentinelbank.common.security.Roles.BRANCH_MANAGER;
import static com.sentinelbank.common.security.Roles.EMPLOYEE;
import static com.sentinelbank.common.security.Roles.LOAN_OFFICER;
import static com.sentinelbank.common.security.Roles.SECURITY_ANALYST;
import static com.sentinelbank.common.security.Roles.TELLER;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;

import com.sentinelbank.common.security.EmployeeClaims;
import com.sentinelbank.common.security.KeycloakRealmRoleConverter;

/**
 * Gateway security: the first line of defense.
 *
 * 1. Every request (except health checks) must carry a valid JWT from Keycloak.
 *    Spring checks its signature, issuer, expiry and audience (see application.yml).
 * 2. Coarse-grained role checks per route. Each service will ALSO check
 *    permissions itself (defense in depth / zero trust): the gateway is not
 *    the only lock on the door.
 * 3. Deny by default: any path not listed below is rejected, so a new route
 *    is never accidentally left open.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, JsonSecurityErrorHandler errorHandler,
                                                  BlockedUserChecker blockedUserChecker) {
        return http
                // Stateless API with bearer tokens: no cookies, so CSRF doesn't apply
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                // Never create a server-side session: every request proves itself with its token
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())

                .authorizeExchange(exchange -> exchange
                        .pathMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()

                        .pathMatchers("/api/banking/**").hasAnyRole(TELLER, LOAN_OFFICER, BRANCH_MANAGER)
                        .pathMatchers("/api/access/**").hasRole(EMPLOYEE)
                        .pathMatchers("/api/audit/**").hasAnyRole(AUDITOR, SECURITY_ANALYST, ADMIN)
                        .pathMatchers("/api/threats/**").hasAnyRole(SECURITY_ANALYST, ADMIN)
                        .pathMatchers("/api/compliance/**").hasAnyRole(AUDITOR, ADMIN)
                        .pathMatchers("/api/alerts/**").hasAnyRole(SECURITY_ANALYST, ADMIN)
                        .pathMatchers("/api/ai/**").hasAnyRole(SECURITY_ANALYST, AUDITOR, ADMIN)

                        .anyExchange().denyAll())

                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler))

                // Record who the user is before the authorization decision, so 403s are logged with a name too
                .addFilterBefore(new AuthenticatedUserFilter(), SecurityWebFiltersOrder.AUTHORIZATION)
                // Then stop anyone threat detection has blocked, whatever their role
                .addFilterBefore(new BlockedUserFilter(blockedUserChecker, errorHandler),
                        SecurityWebFiltersOrder.AUTHORIZATION)
                .build();
    }

    private ReactiveJwtAuthenticationConverterAdapter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoleConverter());
        // Log "ravi.teller" instead of an opaque UUID
        converter.setPrincipalClaimName(EmployeeClaims.USERNAME_CLAIM);
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }
}
