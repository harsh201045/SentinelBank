package com.sentinelbank.audit.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

import com.sentinelbank.audit.web.AuditAccessRecorder;
import com.sentinelbank.common.security.Roles;
import com.sentinelbank.common.web.JsonSecurityErrorHandler;
import com.sentinelbank.common.web.ServiceSecurity;

/** Who may read the audit log. Nobody can change it. */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonSecurityErrorHandler errorHandler,
                                            AuditAccessRecorder recorder) throws Exception {
        return ServiceSecurity.build(http, errorHandler, recorder::denied,
                "/api/audit/**", Roles.AUDITOR, Roles.SECURITY_ANALYST, Roles.ADMIN);
    }
}
