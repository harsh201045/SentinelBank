package com.sentinelbank.common.messaging;

/** The message can never be stored, no matter how often we retry. */
public class InvalidEventException extends RuntimeException {

    public InvalidEventException(String message) {
        super(message);
    }
}
