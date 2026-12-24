package com.sentinelbank.common.web;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Import;

/** Adding web-common as a dependency is enough: Spring Boot finds this class and registers the shared beans. */
@AutoConfiguration
@Import({CorrelationIdMdcFilter.class, JsonSecurityErrorHandler.class, MetricsSecurity.class})
public class WebCommonAutoConfiguration {
}
