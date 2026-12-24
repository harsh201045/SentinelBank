package com.sentinelbank.common.web;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

import com.sentinelbank.common.security.EmployeeClaims;
import com.sentinelbank.common.security.KeycloakRealmRoleConverter;

/**
 * The security rules every service shares. Zero trust: the JWT and the role are
 * checked again here, even though the gateway already did.
 */
public final class ServiceSecurity {

    /** Called when a logged-in employee is refused, so the service can report it. */
    @FunctionalInterface
    public interface DeniedRecorder {
        void record(String username, String endpoint);
    }

    private ServiceSecurity() {
    }

    /** Only these roles may use this path. Everything else, except health checks, is closed. */
    public static SecurityFilterChain build(HttpSecurity http, JsonSecurityErrorHandler errorHandler,
                                            DeniedRecorder recorder, String path, String... roles) throws Exception {
        // The gateway stops wrong-role requests, so a 403 here means someone called this service directly
        AccessDeniedHandler recordAndDeny = (request, response, e) -> {
            recorder.record(CurrentUser.usernameOrAnonymous(), request.getMethod() + " " + request.getRequestURI());
            errorHandler.handle(request, response, e);
        };
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoleConverter());
        converter.setPrincipalClaimName(EmployeeClaims.USERNAME_CLAIM);

        return http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers(path).hasAnyRole(roles)
                        // Spring's error page: let errors render instead of turning into a misleading 403
                        .requestMatchers("/error").permitAll()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(recordAndDeny))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(recordAndDeny))
                .addFilterBefore(new UserMdcFilter(), AuthorizationFilter.class)
                .build();
    }
}
