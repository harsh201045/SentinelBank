package com.sentinelbank.banking.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * Encrypts customer PII (Aadhaar, PAN, phone) with AES-256-GCM.
 *
 * Why GCM: it encrypts AND detects tampering. If anyone changes even one byte
 * of the stored value, decryption fails instead of returning garbage.
 *
 * Why a random IV every time: encrypting the same Aadhaar twice gives two
 * different ciphertexts, so nobody can spot "these two customers have the
 * same number" by comparing database rows.
 *
 * Stored format:  v1:<Base64(IV || ciphertext+tag)>
 * The "v1" prefix lets us rotate to a new key later: new data uses v2, old
 * rows can still be read with the v1 key until they're re-encrypted.
 */
@Component
public class PiiEncryptor {

    private static final String VERSION_PREFIX = "v1:";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;     // recommended size for GCM
    private static final int TAG_BITS = 128;    // authentication tag size

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public PiiEncryptor(PiiProperties properties) {
        this.key = new SecretKeySpec(Keys.decode256BitKey(properties.encryptionKey(), "encryption-key"), "AES");
    }

    public String encrypt(String plaintext) {
        if (plaintext == null) {
            return null;
        }
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = ByteBuffer.allocate(iv.length + ciphertext.length).put(iv).put(ciphertext).array();
            return VERSION_PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException e) {
            throw new PiiCryptoException("PII encryption failed", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null) {
            return null;
        }
        if (!stored.startsWith(VERSION_PREFIX)) {
            throw new PiiCryptoException("Unknown PII encryption format");
        }
        try {
            byte[] combined = Base64.getDecoder().decode(stored.substring(VERSION_PREFIX.length()));
            if (combined.length <= IV_BYTES) {
                throw new PiiCryptoException("PII ciphertext is too short");
            }
            byte[] iv = Arrays.copyOfRange(combined, 0, IV_BYTES);
            byte[] ciphertext = Arrays.copyOfRange(combined, IV_BYTES, combined.length);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // Wrong key, or the data was tampered with. Never include the data in the message.
            throw new PiiCryptoException("PII decryption failed: wrong key or tampered data", e);
        }
    }
}
