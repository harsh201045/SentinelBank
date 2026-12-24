package com.sentinelbank.common.messaging;

import com.sentinelbank.common.event.UserActivityEvent;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Reads a message from the user-activity topic, and refuses it if anything essential is missing. */
public class ActivityEventParser {

    private final JsonMapper json;

    public ActivityEventParser(JsonMapper json) {
        // Money amounts must stay exact: 200000.10 as a double may not be 200000.10 anymore
        this.json = json.rebuild().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    }

    public UserActivityEvent parse(String message) {
        UserActivityEvent event;
        try {
            event = json.readValue(message, UserActivityEvent.class);
        } catch (JacksonException e) {
            // Not the message itself or Jackson's error text: both can contain personal data
            throw new InvalidEventException("Not a valid activity event: " + e.getClass().getSimpleName());
        }
        if (event == null || event.eventId() == null || event.timestamp() == null || isBlank(event.source())
                || isBlank(event.actor()) || isBlank(event.action()) || isBlank(event.outcome())) {
            throw new InvalidEventException("Activity event without eventId, timestamp, source, actor, action or outcome");
        }
        return event;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
