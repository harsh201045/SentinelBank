package com.sentinelbank.compliance.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.sentinelbank.common.keycloak.KeycloakExceptions.KeycloakUnavailableException;
import com.sentinelbank.common.web.ApiError;
import com.sentinelbank.common.web.BaseExceptionHandler;
import com.sentinelbank.common.web.CurrentUser;
import com.sentinelbank.compliance.ComplianceExceptions.CheckAlreadyRunningException;
import com.sentinelbank.compliance.ComplianceExceptions.InvalidPeriodException;
import com.sentinelbank.compliance.config.ComplianceEventPublisher;

import jakarta.servlet.http.HttpServletRequest;

@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ComplianceEventPublisher events;

    public GlobalExceptionHandler(ComplianceEventPublisher events) {
        this.events = events;
    }

    /** Wrong role for this action (@PreAuthorize). */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> accessDenied(HttpServletRequest request) {
        events.denied(CurrentUser.usernameOrAnonymous(), request.getMethod() + " " + request.getRequestURI());
        return error(HttpStatus.FORBIDDEN, "forbidden", "You do not have permission to access this resource.");
    }

    @ExceptionHandler(InvalidPeriodException.class)
    ResponseEntity<ApiError> invalidPeriod(InvalidPeriodException e) {
        return error(HttpStatus.BAD_REQUEST, "bad_request", e.getMessage());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ApiError> missingParameter(MissingServletRequestParameterException e) {
        return error(HttpStatus.BAD_REQUEST, "bad_request", "Missing parameter: " + e.getParameterName());
    }

    @ExceptionHandler(CheckAlreadyRunningException.class)
    ResponseEntity<ApiError> alreadyRunning(CheckAlreadyRunningException e) {
        return error(HttpStatus.CONFLICT, "conflict", e.getMessage());
    }

    @ExceptionHandler(KeycloakUnavailableException.class)
    ResponseEntity<ApiError> keycloakUnavailable(KeycloakUnavailableException e) {
        log.error("Keycloak request failed", e);
        return error(HttpStatus.SERVICE_UNAVAILABLE, "identity_provider_unavailable",
                "Roles can't be read right now, so nothing was checked. Please try again.");
    }
}
