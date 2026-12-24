package com.sentinelbank.common.observability;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;

import io.micrometer.tracing.exporter.SpanExportingPredicate;

@AutoConfiguration
public class ObservabilityAutoConfiguration {

    /** Every service talks to Eureka every few seconds. In Zipkin that would hide the real requests. */
    @Bean
    SpanExportingPredicate ignoreEurekaTraffic() {
        return span -> span.getTags().values().stream().noneMatch(value -> value.contains("/eureka/"));
    }
}
