package com.sentinelbank.common.keycloak;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;

@AutoConfiguration
@EnableConfigurationProperties(KeycloakProperties.class)
@Import(KeycloakClient.class)
public class KeycloakAutoConfiguration {
}
