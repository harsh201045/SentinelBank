package com.sentinelbank.banking.crypto;

/** Thrown when encryption/decryption fails. Never contains the plaintext. */
public class PiiCryptoException extends RuntimeException {

    public PiiCryptoException(String message) {
        super(message);
    }

    public PiiCryptoException(String message, Throwable cause) {
        super(message, cause);
    }
}
