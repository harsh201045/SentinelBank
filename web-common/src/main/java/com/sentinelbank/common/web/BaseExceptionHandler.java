package com.sentinelbank.common.web;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** JSON errors every service needs. Details and stack traces stay in the logs. Services add their own cases. */
public abstract class BaseExceptionHandler {

    private final Logger log = LoggerFactory.getLogger(getClass());

    @ExceptionHandler({NoResourceFoundException.class, HttpRequestMethodNotSupportedException.class})
    ResponseEntity<ApiError> noSuchEndpoint(Exception e) {
        return error(HttpStatus.NOT_FOUND, "not_found", "No such endpoint");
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

    @ExceptionHandler(NotRecordedException.class)
    ResponseEntity<ApiError> notRecorded(NotRecordedException e) {
        log.error("{}", e.getMessage(), e);
        return error(HttpStatus.SERVICE_UNAVAILABLE, "service_unavailable", "This is not available right now. Please try again.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception e) {
        log.error("Unexpected error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "internal_error",
                "Something went wrong. Quote the correlation ID when reporting this.");
    }

    protected static ResponseEntity<ApiError> error(HttpStatus status, String error, String message) {
        return ResponseEntity.status(status).body(new ApiError(status.value(), error, message,
                MDC.get(CorrelationIdMdcFilter.MDC_KEY), Instant.now()));
    }
}
