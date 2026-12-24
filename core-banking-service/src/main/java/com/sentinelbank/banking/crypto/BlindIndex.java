package com.sentinelbank.banking.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * Makes a searchable fingerprint of a PAN without storing the PAN itself.
 *
 * Problem: PANs are encrypted with a random IV, so the same PAN looks different
 * every time and we can't do  WHERE pan = ?
 * Solution: also store HMAC-SHA256(secret key, PAN). Same PAN -> same hash, so
 * we can search and enforce uniqueness, but the hash can't be reversed.
 *
 * Why HMAC and not plain SHA-256: there are only ~10^10 possible PANs, so an
 * attacker could hash them all and look ours up. With a secret key, they can't.
 */
@Component
public class BlindIndex {

    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;

    public BlindIndex(PiiProperties properties) {
        this.key = new SecretKeySpec(Keys.decode256BitKey(properties.hmacKey(), "hmac-key"), ALGORITHM);
    }

    public String of(String value) {
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        try {
            Mac mac = Mac.getInstance(ALGORITHM); // Mac isn't thread-safe, so one per call
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(normalized.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new PiiCryptoException("Blind index computation failed", e);
        }
    }
}
