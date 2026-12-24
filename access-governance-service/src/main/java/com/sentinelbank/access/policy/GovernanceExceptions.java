package com.sentinelbank.access.policy;

import java.util.List;

import org.springframework.security.access.AccessDeniedException;

/** Mapped to HTTP codes in GlobalExceptionHandler. */
public final class GovernanceExceptions {

    private GovernanceExceptions() {
    }

    /** 404. Also used for things the employee may not know about. */
    public static class NotFoundException extends RuntimeException {
    }

    /** 409: conflicts with the current state. */
    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) {
            super(message);
        }
    }

    /** 422: the role can't be combined with what the employee already has. */
    public static class SeparationOfDutiesException extends RuntimeException {
        public SeparationOfDutiesException(String role, List<String> conflicts) {
            super(role + " can't be combined with " + String.join(", ", conflicts) + " (separation of duties)");
        }
    }

    /** 403: this person may not decide about this employee's role. */
    public static class NotYourDecisionException extends AccessDeniedException {
        public NotYourDecisionException(String message) {
            super(message);
        }
    }
}
