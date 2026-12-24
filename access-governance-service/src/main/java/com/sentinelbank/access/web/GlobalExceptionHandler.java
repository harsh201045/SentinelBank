package com.sentinelbank.access.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.sentinelbank.access.config.AccessEventPublisher;
import com.sentinelbank.access.policy.GovernanceExceptions.ConflictException;
import com.sentinelbank.common.keycloak.KeycloakExceptions.KeycloakUnavailableException;
import com.sentinelbank.access.policy.GovernanceExceptions.NotFoundException;
import com.sentinelbank.access.policy.GovernanceExceptions.NotYourDecisionException;
import com.sentinelbank.access.policy.GovernanceExceptions.SeparationOfDutiesException;
import com.sentinelbank.common.keycloak.KeycloakExceptions.UnknownInKeycloakException;
import com.sentinelbank.common.web.ApiError;
import com.sentinelbank.common.web.BaseExceptionHandler;
import com.sentinelbank.common.web.CurrentUser;

import jakarta.servlet.http.HttpServletRequest;

@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final AccessEventPublisher events;

    public GlobalExceptionHandler(AccessEventPublisher events) {
        this.events = events;
    }

    /** Wrong role for this action (@PreAuthorize). */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> accessDenied(HttpServletRequest request) {
        events.denied(CurrentUser.usernameOrAnonymous(), request.getMethod() + " " + request.getRequestURI(), "MISSING_ROLE");
        return error(HttpStatus.FORBIDDEN, "forbidden", "You do not have permission to access this resource.");
    }

    /** Already recorded by the service, with more detail. */
    @ExceptionHandler(NotYourDecisionException.class)
    ResponseEntity<ApiError> notYourDecision(NotYourDecisionException e) {
        return error(HttpStatus.FORBIDDEN, "forbidden", e.getMessage());
    }

    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<ApiError> notFound(NotFoundException e) {
        return error(HttpStatus.NOT_FOUND, "not_found", "Not found");
    }

    @ExceptionHandler(ConflictException.class)
    ResponseEntity<ApiError> conflict(ConflictException e) {
        return error(HttpStatus.CONFLICT, "conflict", e.getMessage());
    }

    @ExceptionHandler(SeparationOfDutiesException.class)
    ResponseEntity<ApiError> separationOfDuties(SeparationOfDutiesException e) {
        return error(HttpStatus.UNPROCESSABLE_CONTENT, "separation_of_duties", e.getMessage());
    }

    @ExceptionHandler(UnknownInKeycloakException.class)
    ResponseEntity<ApiError> unknown(UnknownInKeycloakException e) {
        return error(HttpStatus.UNPROCESSABLE_CONTENT, "unknown_employee", e.getMessage());
    }

    @ExceptionHandler(KeycloakUnavailableException.class)
    ResponseEntity<ApiError> keycloakUnavailable(KeycloakUnavailableException e) {
        log.error("Keycloak request failed", e);
        return error(HttpStatus.SERVICE_UNAVAILABLE, "identity_provider_unavailable",
                "Roles can't be checked right now. Nothing was changed, please try again.");
    }
}
