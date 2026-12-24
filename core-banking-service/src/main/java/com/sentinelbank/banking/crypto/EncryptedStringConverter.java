package com.sentinelbank.banking.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Plugs encryption into JPA: fields marked  @Convert(converter = EncryptedStringConverter.class)
 * are encrypted automatically when saved and decrypted when loaded.
 * The rest of the code just works with normal Strings.
 *
 * Spring Boot lets Hibernate create this converter as a Spring bean, which is
 * how the PiiEncryptor gets injected.
 */
@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String> {

    private final PiiEncryptor encryptor;

    public EncryptedStringConverter(PiiEncryptor encryptor) {
        this.encryptor = encryptor;
    }

    @Override
    public String convertToDatabaseColumn(String plaintext) {
        return encryptor.encrypt(plaintext);
    }

    @Override
    public String convertToEntityAttribute(String stored) {
        return encryptor.decrypt(stored);
    }
}
