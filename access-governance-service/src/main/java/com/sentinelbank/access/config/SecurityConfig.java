package com.sentinelbank.access.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

import com.sentinelbank.common.security.Roles;
import com.sentinelbank.common.web.JsonSecurityErrorHandler;
import com.sentinelbank.common.web.ServiceSecurity;

/** Every employee may ask for access. Who may decide is checked per request (ApprovalPolicy). */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonSecurityErrorHandler errorHandler,
                                            AccessEventPublisher events) throws Exception {
        return ServiceSecurity.build(http, errorHandler, (user, endpoint) -> events.denied(user, endpoint, "MISSING_ROLE"),
                "/api/access/**", Roles.EMPLOYEE);
    }
}
