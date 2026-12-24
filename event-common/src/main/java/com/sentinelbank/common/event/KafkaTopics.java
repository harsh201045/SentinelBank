package com.sentinelbank.common.event;

/** Kafka topic names, shared so that a publisher and a consumer can never disagree on the spelling. */
public final class KafkaTopics {

    /** What employees do: published by core banking and the gateway, read by audit and threat detection. */
    public static final String USER_ACTIVITY = "user-activity";

    /** Who asked for, approved, got or lost which role. Same message format as user-activity. */
    public static final String ACCESS_EVENTS = "access-events";

    /** Problems the daily compliance checks found. Same message format as user-activity. */
    public static final String COMPLIANCE_VIOLATIONS = "compliance-violations";

    /** Incidents that need a human: published by threat detection, read by the alert and AI services (later phases). */
    public static final String THREAT_ALERTS = "threat-alerts";

    /** Same number everywhere: whichever service starts first creates the topic. */
    public static final int PARTITIONS = 3;

    private KafkaTopics() {
    }
}
