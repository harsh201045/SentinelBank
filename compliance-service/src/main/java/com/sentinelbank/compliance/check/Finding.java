package com.sentinelbank.compliance.check;

/** Something a check found right now. subject tells two findings of the same rule and employee apart. */
public record Finding(Rule rule, String employee, String subject, String description) {
}
