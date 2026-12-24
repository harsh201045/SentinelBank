package com.sentinelbank.ai.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.sentinelbank.ai.AiExceptions.AiUnavailableException;
import com.sentinelbank.ai.AiExceptions.DependencyUnavailableException;
import com.sentinelbank.ai.AiExceptions.NotAnswerableException;
import com.sentinelbank.ai.AiExceptions.NotFoundException;
import com.sentinelbank.ai.AiExceptions.TooManyQuestionsException;
import com.sentinelbank.common.messaging.ActivitySender;
import com.sentinelbank.common.web.ApiError;
import com.sentinelbank.common.web.BaseExceptionHandler;
import com.sentinelbank.common.web.CurrentUser;

import jakarta.servlet.http.HttpServletRequest;

@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ActivitySender activity;

    public GlobalExceptionHandler(ActivitySender activity) {
        this.activity = activity;
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> accessDenied(HttpServletRequest request) {
        activity.denied(CurrentUser.usernameOrAnonymous(), request.getMethod() + " " + request.getRequestURI());
        return error(HttpStatus.FORBIDDEN, "forbidden", "You do not have permission to access this resource.");
    }

    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<ApiError> notFound(NotFoundException e) {
        return error(HttpStatus.NOT_FOUND, "not_found", "Not found");
    }

    @ExceptionHandler(NotAnswerableException.class)
    ResponseEntity<ApiError> notAnswerable(NotAnswerableException e) {
        return error(HttpStatus.UNPROCESSABLE_CONTENT, "question_not_answerable", e.getMessage());
    }

    @ExceptionHandler(TooManyQuestionsException.class)
    ResponseEntity<ApiError> tooManyQuestions(TooManyQuestionsException e) {
        return error(HttpStatus.TOO_MANY_REQUESTS, "too_many_questions", "Too many AI requests. Try again in a minute.");
    }

    @ExceptionHandler(AiUnavailableException.class)
    ResponseEntity<ApiError> aiUnavailable(AiUnavailableException e) {
        log.error("AI request failed: {}", e.getMessage(), e.getCause());
        return error(HttpStatus.SERVICE_UNAVAILABLE, "ai_unavailable",
                "The AI is not available right now, or its usage limit is reached. The audit log search and the incident list still work.");
    }

    @ExceptionHandler(DependencyUnavailableException.class)
    ResponseEntity<ApiError> dependencyUnavailable(DependencyUnavailableException e) {
        log.error("{}", e.getMessage(), e);
        return error(HttpStatus.SERVICE_UNAVAILABLE, "service_unavailable", "This is not available right now. Please try again.");
    }
}
