package com.sentinelbank.common.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * JSON 401/403 for requests rejected by the security filters (before reaching a controller).
 * Same body shape as the gateway. Never reveals why a token was rejected.
 */
public class JsonSecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"sentinelbank\"");
        write(response, 401, "unauthorized", "A valid access token is required.");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
            throws IOException {
        write(response, 403, "forbidden", "You do not have permission to access this resource.");
    }

    private static void write(HttpServletResponse response, int status, String error, String message)
            throws IOException {
        String correlationId = MDC.get(CorrelationIdMdcFilter.MDC_KEY);
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // Only constants and an already-validated correlation ID go in, so hand-built JSON is safe
        response.getWriter().write("""
                {"status":%d,"error":"%s","message":"%s","correlationId":"%s","timestamp":"%s"}"""
                .formatted(status, error, message, correlationId != null ? correlationId : "", Instant.now()));
    }
}
