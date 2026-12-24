package com.sentinelbank.audit.chain;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * Computes the hash that links an entry to the one before it:
 *   hash = HMAC-SHA256(secret key, all fields of the entry + previous entry's hash)
 *
 * Why HMAC and not plain SHA-256: anyone can compute SHA-256. An attacker with
 * database access could edit entry 2 and then recalculate every hash after it, and
 * the chain would look perfect. Without the key, which isn't in the database, they can't.
 */
@Component
public class ChainHasher {

    /** The "previous hash" of the very first entry. */
    public static final String GENESIS_HASH = "0".repeat(64);

    private static final String ALGORITHM = "HmacSHA256";
    private static final int KEY_BYTES = 32;
    /** Part of every hash. If the list of fields ever changes, old entries can still be verified the old way. */
    private static final String FORMAT_VERSION = "v1";

    private final SecretKeySpec key;

    public ChainHasher(AuditProperties properties) {
        this.key = new SecretKeySpec(decodeKey(properties.chainKey()), ALGORITHM);
    }

    /** The hash the entry should have, from its other fields. The hash stored in the entry is ignored. */
    public String hash(AuditEntry e) {
        StringBuilder data = new StringBuilder();
        append(data, FORMAT_VERSION);
        append(data, Long.toString(e.sequence()));
        append(data, e.eventId().toString());
        append(data, e.source());
        append(data, micros(e.occurredAt()));
        append(data, micros(e.recordedAt()));
        append(data, e.correlationId());
        append(data, e.clientIp());
        append(data, e.actor());
        append(data, e.action());
        append(data, e.resourceType());
        append(data, e.resourceId());
        append(data, e.branch());
        append(data, e.outcome());
        append(data, e.details());
        append(data, e.previousHash());
        try {
            Mac mac = Mac.getInstance(ALGORITHM); // Mac isn't thread-safe, so one per call
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(data.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Audit hash computation failed", ex);
        }
    }

    /**
     * Writes each value with its length in front: "11:ravi.teller" can't be confused with anything else.
     * Simply joining the values would let someone move characters from one field to the
     * next ("ab" + "c" and "a" + "bc" look the same) without changing the hash.
     */
    private static void append(StringBuilder data, String value) {
        if (value == null) {
            data.append("-;"); // different from an empty value, which is "0:;"
        } else {
            data.append(value.length()).append(':').append(value).append(';');
        }
    }

    /** PostgreSQL stores microseconds, so that is the precision we hash. */
    private static String micros(Instant instant) {
        return Long.toString(ChronoUnit.MICROS.between(Instant.EPOCH, instant));
    }

    private static byte[] decodeKey(String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException("Missing key: sentinelbank.audit.chain-key (AUDIT_CHAIN_HMAC_KEY)");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Key sentinelbank.audit.chain-key is not valid Base64");
        }
        if (key.length != KEY_BYTES) {
            throw new IllegalStateException("Key sentinelbank.audit.chain-key must be 256 bits (32 bytes), got "
                    + key.length + " bytes");
        }
        return key;
    }
}
