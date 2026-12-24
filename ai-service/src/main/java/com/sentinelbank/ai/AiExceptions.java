package com.sentinelbank.ai;

/** Mapped to HTTP codes in GlobalExceptionHandler. */
public final class AiExceptions {

    private AiExceptions() {
    }

    /** 503: the AI provider can't be reached, refused, or gave an unusable answer. */
    public static class AiUnavailableException extends RuntimeException {
        public AiUnavailableException(String message) {
            super(message);
        }

        public AiUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** 503: Elasticsearch or another service we need doesn't answer. */
    public static class DependencyUnavailableException extends RuntimeException {
        public DependencyUnavailableException(String name, Throwable cause) {
            super(name + " request failed", cause);
        }
    }

    /** 422: the question can't be answered from the activity log. */
    public static class NotAnswerableException extends RuntimeException {
        public NotAnswerableException(String message) {
            super(message);
        }
    }

    /** 404 */
    public static class NotFoundException extends RuntimeException {
    }

    /** 429 */
    public static class TooManyQuestionsException extends RuntimeException {
    }
}
