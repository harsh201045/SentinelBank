package com.sentinelbank.common.web;

import java.time.Instant;

/** The same error shape as the gateway uses, so clients handle every error the same way. */
public record ApiError(int status, String error, String message, String correlationId, Instant timestamp) {
}
