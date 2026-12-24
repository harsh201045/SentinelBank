package com.sentinelbank.threat.web;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.sentinelbank.common.web.ApiError;
import com.sentinelbank.common.web.CorrelationIdMdcFilter;
import com.sentinelbank.common.web.CurrentUser;
import com.sentinelbank.threat.config.ActivityPublisher;
import com.sentinelbank.threat.incident.ThreatExceptions.ConflictException;
import com.sentinelbank.threat.incident.ThreatExceptions.NotFoundException;
import com.sentinelbank.threat.incident.ThreatExceptions.OwnCaseException;

import jakarta.servlet.http.HttpServletRequest;

/** Clean JSON errors, in the same shape as every other service. Details stay in the logs. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ActivityPublisher publisher;

    public GlobalExceptionHandler(ActivityPublisher publisher) {
        this.publisher = publisher;
    }

    /** Wrong role for this action (@PreAuthorize), or an analyst deciding about themselves. */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> accessDenied(AccessDeniedException e, HttpServletRequest request) {
        boolean ownCase = e instanceof OwnCaseException;
        publisher.denied(CurrentUser.usernameOrAnonymous(), request.getMethod() + " " + request.getRequestURI(),
                ownCase ? "OWN_CASE" : "MISSING_ROLE");
        return error(HttpStatus.FORBIDDEN, "forbidden", ownCase ? e.getMessage()
                : "You do not have permission to access this resource.");
    }

    @ExceptionHandler(ConflictException.class)
    ResponseEntity<ApiError> conflict(ConflictException e) {
        return error(HttpStatus.CONFLICT, "conflict", e.getMessage());
    }

    @ExceptionHandler({NotFoundException.class, NoResourceFoundException.class,
            HttpRequestMethodNotSupportedException.class})
    ResponseEntity<ApiError> notFound(Exception e) {
        return error(HttpStatus.NOT_FOUND, "not_found", "No such resource");
    }

    @ExceptionHandler({HandlerMethodValidationException.class, MethodArgumentNotValidException.class,
            HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiError> badRequest(Exception e) {
        String message = switch (e) {
            case MethodArgumentTypeMismatchException m -> "Invalid value for parameter: " + m.getName();
            case MethodArgumentNotValidException m -> m.getBindingResult().getFieldErrors().stream()
                    .map(f -> f.getField() + " " + f.getDefaultMessage()).findFirst().orElse("Invalid request body");
            case HttpMessageNotReadableException ignored -> "Request body is missing or not valid JSON";
            default -> "Invalid request parameter";
        };
        return error(HttpStatus.BAD_REQUEST, "bad_request", message);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception e) {
        log.error("Unexpected error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "internal_error",
                "Something went wrong. Quote the correlation ID when reporting this.");
    }

    private static ResponseEntity<ApiError> error(HttpStatus status, String error, String message) {
        return ResponseEntity.status(status).body(new ApiError(status.value(), error, message,
                MDC.get(CorrelationIdMdcFilter.MDC_KEY), Instant.now()));
    }
}
