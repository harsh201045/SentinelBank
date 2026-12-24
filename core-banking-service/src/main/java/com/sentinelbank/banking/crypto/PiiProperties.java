package com.sentinelbank.banking.crypto;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Keys for protecting customer PII. Both are Base64-encoded 256-bit random keys.
 *
 * Two separate keys on purpose: if the blind-index key ever leaked, the attacker
 * still couldn't decrypt anything, and vice versa.
 */
@ConfigurationProperties(prefix = "sentinelbank.pii")
public record PiiProperties(String encryptionKey, String hmacKey) {
}
