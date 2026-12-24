package com.sentinelbank.common.web;

import java.io.IOException;

import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import com.sentinelbank.common.security.EmployeeClaims;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Adds the logged-in employee's username to the logging context.
 * Deliberately NOT a @Component: it's added inside the security chain (after the
 * token is checked), and a @Component would make Spring Boot register it a second time.
 * The MDC is cleared by CorrelationIdMdcFilter at the end of the request.
 */
public class UserMdcFilter extends OncePerRequestFilter {

    public static final String MDC_KEY = "user";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            MDC.put(MDC_KEY, EmployeeClaims.username(jwtAuth.getToken()));
        }
        chain.doFilter(request, response);
    }
}
