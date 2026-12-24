package com.sentinelbank.common.web;

/** 503: the action couldn't be recorded for the audit log, so it isn't allowed to happen. */
public class NotRecordedException extends RuntimeException {

    public NotRecordedException(Throwable cause) {
        super("Activity event couldn't be recorded", cause);
    }
}
