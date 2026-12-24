package com.sentinelbank.audit.web;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.sentinelbank.common.web.ApiError;
import com.sentinelbank.common.web.CorrelationIdMdcFilter;
import com.sentinelbank.common.web.CurrentUser;

import jakarta.servlet.http.HttpServletRequest;

/** Clean JSON errors, in the same shape as every other service. Details stay in the logs. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final AuditAccessRecorder recorder;

    public GlobalExceptionHandler(AuditAccessRecorder recorder) {
        this.recorder = recorder;
    }

    /** Wrong role for this action (@PreAuthorize). */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> accessDenied(HttpServletRequest request) {
        recorder.denied(CurrentUser.usernameOrAnonymous(), request.getMethod() + " " + request.getRequestURI());
        return error(HttpStatus.FORBIDDEN, "forbidden", "You do not have permission to access this resource.");
    }

    @ExceptionHandler({ResponseStatusException.class, NoResourceFoundException.class,
            HttpRequestMethodNotSupportedException.class})
    ResponseEntity<ApiError> notFound(Exception e) {
        return error(HttpStatus.NOT_FOUND, "not_found", "No such audit entry or endpoint");
    }

    @ExceptionHandler({HandlerMethodValidationException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiError> badRequest(Exception e) {
        String message = e instanceof MethodArgumentTypeMismatchException m
                ? "Invalid value for parameter: " + m.getName()
                : "Invalid request parameter";
        return error(HttpStatus.BAD_REQUEST, "bad_request", message);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiError> badRequest(IllegalArgumentException e) {
        return error(HttpStatus.BAD_REQUEST, "bad_request", e.getMessage());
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
