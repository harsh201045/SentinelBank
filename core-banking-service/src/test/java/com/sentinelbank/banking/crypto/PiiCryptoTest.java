package com.sentinelbank.banking.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class PiiCryptoTest {

    private static final String KEY_A = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String KEY_B = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    private final PiiEncryptor encryptor = new PiiEncryptor(new PiiProperties(KEY_A, KEY_B));

    @Test
    void encryptsAndDecryptsBackToTheOriginal() {
        String stored = encryptor.encrypt("483920175634");

        assertThat(stored).startsWith("v1:").doesNotContain("483920175634");
        assertThat(encryptor.decrypt(stored)).isEqualTo("483920175634");
    }

    @Test
    void sameValueEncryptsDifferentlyEveryTime() {
        // Random IV: nobody can tell two customers share a value by comparing rows
        assertThat(encryptor.encrypt("AKRPS4821K")).isNotEqualTo(encryptor.encrypt("AKRPS4821K"));
    }

    @Test
    void tamperedCiphertextIsRejected() {
        String stored = encryptor.encrypt("483920175634");
        byte[] raw = Base64.getDecoder().decode(stored.substring(3));
        raw[raw.length - 1] ^= 1; // flip one bit
        String tampered = "v1:" + Base64.getEncoder().encodeToString(raw);

        assertThatThrownBy(() -> encryptor.decrypt(tampered))
                .isInstanceOf(PiiCryptoException.class)
                .hasMessageNotContaining("483920175634");
    }

    @Test
    void wrongKeyCannotDecrypt() {
        String stored = encryptor.encrypt("483920175634");
        PiiEncryptor otherKey = new PiiEncryptor(new PiiProperties(KEY_B, KEY_A));

        assertThatThrownBy(() -> otherKey.decrypt(stored)).isInstanceOf(PiiCryptoException.class);
    }

    @Test
    void refusesToStartWithMissingOrWeakKeys() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]); // 128-bit: too small

        assertThatThrownBy(() -> new PiiEncryptor(new PiiProperties(null, KEY_B)))
                .hasMessageContaining("Missing key");
        assertThatThrownBy(() -> new PiiEncryptor(new PiiProperties(shortKey, KEY_B)))
                .hasMessageContaining("256 bits");
        assertThatThrownBy(() -> new PiiEncryptor(new PiiProperties("not base64!!", KEY_B)))
                .hasMessageContaining("Base64");
    }

    @Test
    void blindIndexIsStableCaseInsensitiveAndKeyed() {
        BlindIndex index = new BlindIndex(new PiiProperties(KEY_A, KEY_B));
        BlindIndex otherKey = new BlindIndex(new PiiProperties(KEY_A, KEY_A));

        assertThat(index.of("AKRPS4821K")).hasSize(64).isEqualTo(index.of(" akrps4821k "));
        assertThat(index.of("AKRPS4821K")).isNotEqualTo(index.of("AKRPS4821L"));
        // Without the secret key, an attacker can't compute the same hash
        assertThat(index.of("AKRPS4821K")).isNotEqualTo(otherKey.of("AKRPS4821K"));
    }

    @Test
    void masksValues() {
        assertThat(Masking.aadhaar("483920175634")).isEqualTo("XXXX-XXXX-5634");
        assertThat(Masking.pan("AKRPS4821K")).isEqualTo("XXXXXX821K");
        assertThat(Masking.phone("9820011223")).isEqualTo("XXXXXX1223");
        assertThat(Masking.email("meera.nair@example.com")).isEqualTo("m***@example.com");
        assertThat(Masking.aadhaar(null)).isEqualTo("XXXX-XXXX-XXXX");
        assertThat(Masking.email("broken")).isEqualTo("***");
    }
}
