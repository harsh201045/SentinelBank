package com.sentinelbank.compliance;

public final class ComplianceExceptions {

    private ComplianceExceptions() {
    }

    /** 409 */
    public static class CheckAlreadyRunningException extends RuntimeException {
        public CheckAlreadyRunningException() {
            super("A compliance check is already running");
        }
    }

    /** 400 */
    public static class InvalidPeriodException extends RuntimeException {
        public InvalidPeriodException(String message) {
            super(message);
        }
    }
}
