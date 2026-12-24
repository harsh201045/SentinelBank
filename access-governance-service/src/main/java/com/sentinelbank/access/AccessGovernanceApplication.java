package com.sentinelbank.access;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Decides who may have which role: requests, approvals, separation of duties and quarterly reviews. */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class AccessGovernanceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AccessGovernanceApplication.class, args);
    }
}
