package com.sentinelbank.threat.incident;

import org.springframework.security.access.AccessDeniedException;

/** Mapped to HTTP codes in GlobalExceptionHandler. */
public final class ThreatExceptions {

    private ThreatExceptions() {
    }

    /** 404 */
    public static class NotFoundException extends RuntimeException {
    }

    /** 409: conflicts with the current state. */
    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) {
            super(message);
        }
    }

    /** 403: an analyst tried to decide about themselves. */
    public static class OwnCaseException extends AccessDeniedException {
        public OwnCaseException() {
            super("You cannot decide about your own case");
        }
    }
}
