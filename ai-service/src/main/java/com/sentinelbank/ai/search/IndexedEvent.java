package com.sentinelbank.ai.search;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;

import com.sentinelbank.common.event.UserActivityEvent;

/** One activity event as stored in Elasticsearch. minuteOfDay (Indian time) makes "after 10 PM" searchable. */
public record IndexedEvent(
        String eventId,
        String timestamp,
        int minuteOfDay,
        String source,
        String actor,
        String action,
        String resourceType,
        String resourceId,
        String branch,
        String outcome,
        String clientIp,
        String correlationId,
        Boolean vip,
        Map<String, Object> details) {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    static IndexedEvent of(UserActivityEvent e) {
        ZonedDateTime local = e.timestamp().atZone(ZONE);
        Map<String, Object> details = e.details() != null ? e.details() : Map.of();
        return new IndexedEvent(e.eventId().toString(), e.timestamp().toString(), minuteOf(local.toLocalTime()),
                e.source(), e.actor(), e.action(), e.resourceType(), e.resourceId(), e.branch(), e.outcome(),
                e.clientIp(), e.correlationId(), details.get("vip") instanceof Boolean vip ? vip : null, details);
    }

    static int minuteOf(LocalTime time) {
        return time.getHour() * 60 + time.getMinute();
    }
}
