package com.sentinelbank.alert.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

import com.sentinelbank.common.messaging.ActivitySender;
import com.sentinelbank.common.security.Roles;
import com.sentinelbank.common.web.JsonSecurityErrorHandler;
import com.sentinelbank.common.web.ServiceSecurity;

/** The same people who may read incidents. */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonSecurityErrorHandler errorHandler,
                                            ActivitySender activity) throws Exception {
        return ServiceSecurity.build(http, errorHandler, activity::denied,
                "/api/alerts/**", Roles.SECURITY_ANALYST, Roles.ADMIN);
    }
}
