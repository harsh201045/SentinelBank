package com.sentinelbank.threat;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Watches employee activity, scores the risk, opens incidents and blocks dangerous users. */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class ThreatDetectionApplication {

    public static void main(String[] args) {
        SpringApplication.run(ThreatDetectionApplication.class, args);
    }
}
