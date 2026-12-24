package com.sentinelbank.banking.service;

import org.springframework.security.access.AccessDeniedException;

/** All business exceptions of the banking service, in one place. Mapped to HTTP codes in GlobalExceptionHandler. */
public final class BankingExceptions {

    private BankingExceptions() {
    }

    /** 404 */
    public static class NotFoundException extends RuntimeException {
        public NotFoundException(String message) {
            super(message);
        }
    }

    /** 422: the request is valid, but a banking rule forbids it (insufficient funds, frozen account...). */
    public static class BusinessRuleException extends RuntimeException {
        public BusinessRuleException(String message) {
            super(message);
        }
    }

    /** 409: conflicts with the current state (already approved, idempotency key reused...). */
    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) {
            super(message);
        }
    }

    /** 403: the employee tried to touch data of a branch they don't belong to. */
    public static class BranchAccessDeniedException extends AccessDeniedException {
        private final String branch;

        public BranchAccessDeniedException(String branch) {
            super("Access to branch data denied");
            this.branch = branch;
        }

        public String getBranch() {
            return branch;
        }
    }

    /** 403: maker-checker violation, e.g. approving your own transfer. */
    public static class SeparationOfDutiesException extends AccessDeniedException {
        public SeparationOfDutiesException(String message) {
            super(message);
        }
    }
}
