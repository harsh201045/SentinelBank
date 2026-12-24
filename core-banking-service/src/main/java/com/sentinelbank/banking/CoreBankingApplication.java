package com.sentinelbank.banking;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Mock core banking system: the "bank" whose employees SentinelBank watches.
 * Customers, accounts and transfers, with PII encrypted at rest and masked in responses.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class CoreBankingApplication {

    public static void main(String[] args) {
        SpringApplication.run(CoreBankingApplication.class, args);
    }
}
