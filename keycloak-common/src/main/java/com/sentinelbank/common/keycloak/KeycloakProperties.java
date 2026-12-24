package com.sentinelbank.common.keycloak;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sentinelbank.keycloak")
public record KeycloakProperties(String baseUrl, String realm, String clientId, String clientSecret) {

    public KeycloakProperties {
        if (clientSecret == null || clientSecret.isBlank()) {
            throw new IllegalStateException("Missing Keycloak client secret: see .env.example");
        }
    }

    @Override
    public String toString() { // never print the secret
        return "KeycloakProperties[baseUrl=" + baseUrl + ", realm=" + realm + ", clientId=" + clientId + "]";
    }
}
