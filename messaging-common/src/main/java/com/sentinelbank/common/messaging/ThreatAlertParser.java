package com.sentinelbank.common.messaging;

import com.sentinelbank.common.event.ThreatAlert;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Reads a message from the threat-alerts topic, and refuses it if anything essential is missing. */
public class ThreatAlertParser {

    private final JsonMapper json;

    public ThreatAlertParser(JsonMapper json) {
        this.json = json;
    }

    public ThreatAlert parse(String message) {
        ThreatAlert alert;
        try {
            alert = json.readValue(message, ThreatAlert.class);
        } catch (JacksonException e) {
            throw new InvalidEventException("Not a valid threat alert: " + e.getClass().getSimpleName());
        }
        if (alert == null || alert.alertId() == null || alert.employee() == null || alert.reasons() == null) {
            throw new InvalidEventException("Threat alert without alertId, employee or reasons");
        }
        return alert;
    }
}
