package com.sentinelbank.banking.config;

import static com.sentinelbank.common.security.Roles.BRANCH_MANAGER;
import static com.sentinelbank.common.security.Roles.LOAN_OFFICER;
import static com.sentinelbank.common.security.Roles.TELLER;

import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

import com.sentinelbank.banking.activity.ActivityAction;
import com.sentinelbank.banking.activity.ActivityRecorder;
import com.sentinelbank.common.security.EmployeeClaims;
import com.sentinelbank.common.security.KeycloakRealmRoleConverter;
import com.sentinelbank.common.web.CurrentUser;
import com.sentinelbank.common.web.JsonSecurityErrorHandler;
import com.sentinelbank.common.web.UserMdcFilter;

/**
 * Zero trust: this service does NOT trust that "the gateway already checked".
 * It validates the JWT itself and enforces roles at three levels:
 *   1. URL rules below (coarse)
 *   2. @PreAuthorize on each endpoint (per action, e.g. only managers approve)
 *   3. BranchAccessPolicy in the services (per record: only your own branch)
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonSecurityErrorHandler errorHandler,
                                            ActivityRecorder recorder) throws Exception {
        // The gateway stops wrong-role requests, so a 403 here means someone called this service directly
        AccessDeniedHandler recordAndDeny = (request, response, e) -> {
            recorder.denied(CurrentUser.usernameOrAnonymous(), ActivityAction.ACCESS_DENIED, "endpoint",
                    request.getMethod() + " " + request.getRequestURI(), null, Map.of("reason", "MISSING_ROLE"));
            errorHandler.handle(request, response, e);
        };
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/api/banking/**").hasAnyRole(TELLER, LOAN_OFFICER, BRANCH_MANAGER)
                        // Spring's error page: let errors render instead of turning into a misleading 403
                        .requestMatchers("/error").permitAll()
                        .anyRequest().denyAll())

                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(recordAndDeny))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(recordAndDeny))

                // Once the token is validated, put the username into every log line
                .addFilterBefore(new UserMdcFilter(), AuthorizationFilter.class)
                .build();
    }

    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoleConverter());
        converter.setPrincipalClaimName(EmployeeClaims.USERNAME_CLAIM);
        return converter;
    }
}
