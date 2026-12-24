package com.sentinelbank.threat.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

import com.sentinelbank.common.security.Roles;
import com.sentinelbank.common.web.JsonSecurityErrorHandler;
import com.sentinelbank.common.web.ServiceSecurity;

/** Only the security team sees risk scores and incidents. */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonSecurityErrorHandler errorHandler,
                                            ActivityPublisher recorder) throws Exception {
        return ServiceSecurity.build(http, errorHandler, (user, endpoint) -> recorder.denied(user, endpoint, "MISSING_ROLE"),
                "/api/threats/**", Roles.SECURITY_ANALYST, Roles.ADMIN);
    }
}
