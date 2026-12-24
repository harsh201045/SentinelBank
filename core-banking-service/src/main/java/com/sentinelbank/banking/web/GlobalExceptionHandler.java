package com.sentinelbank.banking.web;

import java.time.Instant;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.sentinelbank.banking.activity.ActivityAction;
import com.sentinelbank.banking.activity.ActivityRecorder;
import com.sentinelbank.banking.security.CurrentEmployeeProvider;
import com.sentinelbank.banking.service.BankingExceptions.BranchAccessDeniedException;
import com.sentinelbank.banking.service.BankingExceptions.BusinessRuleException;
import com.sentinelbank.banking.service.BankingExceptions.ConflictException;
import com.sentinelbank.banking.service.BankingExceptions.NotFoundException;
import com.sentinelbank.banking.service.BankingExceptions.SeparationOfDutiesException;
import com.sentinelbank.common.web.ApiError;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Turns exceptions into clean JSON errors.
 * Unexpected errors return a generic message: stack traces and SQL details stay in the logs.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ActivityRecorder recorder;
    private final CurrentEmployeeProvider currentEmployee;

    public GlobalExceptionHandler(ActivityRecorder recorder, CurrentEmployeeProvider currentEmployee) {
        this.recorder = recorder;
        this.currentEmployee = currentEmployee;
    }

    @ExceptionHandler(SeparationOfDutiesException.class)
    ResponseEntity<ApiError> separationOfDuties(SeparationOfDutiesException e) {
        // Already recorded as SEPARATION_OF_DUTIES_VIOLATION by the service, with full details
        return error(HttpStatus.FORBIDDEN, "forbidden", e.getMessage());
    }

    /** Wrong role (@PreAuthorize) or wrong branch (ABAC). Every denial is recorded: probing is a threat signal. */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> accessDenied(AccessDeniedException e, HttpServletRequest request) {
        String branch = e instanceof BranchAccessDeniedException b ? b.getBranch() : null;
        recorder.denied(currentEmployee.usernameOrAnonymous(), ActivityAction.ACCESS_DENIED, "endpoint",
                request.getMethod() + " " + request.getRequestURI(), branch,
                Map.of("reason", branch != null ? "OTHER_BRANCH" : "MISSING_ROLE"));
        return error(HttpStatus.FORBIDDEN, "forbidden", "You do not have permission to access this resource.");
    }

    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<ApiError> notFound(NotFoundException e) {
        return error(HttpStatus.NOT_FOUND, "not_found", e.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    ResponseEntity<ApiError> conflict(ConflictException e) {
        return error(HttpStatus.CONFLICT, "conflict", e.getMessage());
    }

    @ExceptionHandler(BusinessRuleException.class)
    ResponseEntity<ApiError> businessRule(BusinessRuleException e) {
        return error(HttpStatus.UNPROCESSABLE_CONTENT, "business_rule_violation", e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> invalidBody(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + " " + f.getDefaultMessage())
                .findFirst().orElse("Invalid request body");
        return error(HttpStatus.BAD_REQUEST, "bad_request", message);
    }

    @ExceptionHandler({HandlerMethodValidationException.class, MissingRequestHeaderException.class,
            MissingServletRequestParameterException.class, HttpMessageNotReadableException.class,
            IllegalArgumentException.class})
    ResponseEntity<ApiError> badRequest(Exception e) {
        String message = switch (e) {
            case MissingRequestHeaderException m -> "Missing required header: " + m.getHeaderName();
            case MissingServletRequestParameterException m -> "Missing required parameter: " + m.getParameterName();
            case HttpMessageNotReadableException ignored -> "Request body is missing or not valid JSON";
            case IllegalArgumentException i -> i.getMessage();
            default -> "Invalid request parameter";
        };
        return error(HttpStatus.BAD_REQUEST, "bad_request", message);
    }

    @ExceptionHandler({NoResourceFoundException.class, HttpRequestMethodNotSupportedException.class})
    ResponseEntity<ApiError> noSuchEndpoint(Exception e) {
        return error(HttpStatus.NOT_FOUND, "not_found", "No such endpoint");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception e) {
        log.error("Unexpected error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "internal_error",
                "Something went wrong. Quote the correlation ID when reporting this.");
    }

    private static ResponseEntity<ApiError> error(HttpStatus status, String error, String message) {
        return ResponseEntity.status(status)
                .body(new ApiError(status.value(), error, message, MDC.get("correlationId"), Instant.now()));
    }
}
