package com.sentinelbank.common.keycloak;

public final class KeycloakExceptions {

    private KeycloakExceptions() {
    }

    /** Keycloak didn't answer or refused. Nothing was changed. */
    public static class KeycloakUnavailableException extends RuntimeException {
        public KeycloakUnavailableException(Throwable cause) {
            super("Keycloak request failed", cause);
        }
    }

    /** The employee or role doesn't exist in Keycloak. */
    public static class UnknownInKeycloakException extends RuntimeException {
        public UnknownInKeycloakException(String what) {
            super(what + " doesn't exist in Keycloak");
        }
    }
}
