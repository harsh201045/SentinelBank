package com.sentinelbank.audit.chain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ChainHasherTest {

    private static final String KEY_1 = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
    private static final String KEY_2 = "ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=";

    private final ChainHasher hasher = new ChainHasher(new AuditProperties(KEY_1));

    @Test
    void sameEntrySameHash() {
        assertThat(hasher.hash(entry("ravi.teller", "VIEW", "0"))).hasSize(64)
                .isEqualTo(hasher.hash(entry("ravi.teller", "VIEW", "0")));
    }

    @Test
    void hashDependsOnDataPreviousHashAndKey() {
        String original = hasher.hash(entry("ravi.teller", "VIEW", "0"));

        assertThat(hasher.hash(entry("anita.loans", "VIEW", "0"))).isNotEqualTo(original);
        assertThat(hasher.hash(entry("ravi.teller", "VIEW", "1"))).isNotEqualTo(original);
        assertThat(new ChainHasher(new AuditProperties(KEY_2)).hash(entry("ravi.teller", "VIEW", "0")))
                .isNotEqualTo(original);
    }

    @Test
    void movingCharactersBetweenFieldsChangesTheHash() {
        assertThat(hasher.hash(entry("ab", "c", "0"))).isNotEqualTo(hasher.hash(entry("a", "bc", "0")));
    }

    @Test
    void refusesAMissingOrWeakKey() {
        assertThatThrownBy(() -> new ChainHasher(new AuditProperties(""))).hasMessageContaining("Missing key");
        assertThatThrownBy(() -> new ChainHasher(new AuditProperties("c2hvcnQ="))).hasMessageContaining("256 bits");
        assertThatThrownBy(() -> new ChainHasher(new AuditProperties("not base64!"))).hasMessageContaining("Base64");
    }

    private static AuditEntry entry(String actor, String action, String previousHash) {
        Instant time = Instant.parse("2026-12-24T01:45:00Z");
        return new AuditEntry(1, new UUID(1, 1), "test", time, time, null, null, actor, action, null, null, null,
                "SUCCESS", "{}", previousHash, null);
    }
}
