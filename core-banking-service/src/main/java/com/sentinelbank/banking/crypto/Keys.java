package com.sentinelbank.banking.crypto;

import java.util.Base64;

final class Keys {

    private static final int KEY_BYTES = 32; // 256 bits

    private Keys() {
    }

    /** Decodes a Base64 key and fails fast (at startup) if it's missing or the wrong size. */
    static byte[] decode256BitKey(String base64, String propertyName) {
        if (base64 == null || base64.isBlank()) {
            throw new PiiCryptoException("Missing key: sentinelbank.pii." + propertyName);
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new PiiCryptoException("Key sentinelbank.pii." + propertyName + " is not valid Base64");
        }
        if (key.length != KEY_BYTES) {
            throw new PiiCryptoException("Key sentinelbank.pii." + propertyName
                    + " must be 256 bits (32 bytes), got " + key.length + " bytes");
        }
        return key;
    }
}
