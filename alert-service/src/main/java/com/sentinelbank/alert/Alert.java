package com.sentinelbank.alert;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One thing the security team should know. reference is safe to send to outside services:
 * it never contains a name. link: where to read more.
 */
public record Alert(UUID id, String severity, String reference, String title, String employee, List<String> details,
                    String link, Instant time) {
}
