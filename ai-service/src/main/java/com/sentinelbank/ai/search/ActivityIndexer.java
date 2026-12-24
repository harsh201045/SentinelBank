package com.sentinelbank.ai.search;

import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.messaging.ActivityEventParser;

/**
 * Copies every activity event into Elasticsearch. The copy is for searching only: the evidence
 * is the hash chain in the audit service. An event that arrives twice overwrites itself.
 */
@Component
public class ActivityIndexer {

    private static final Logger log = LoggerFactory.getLogger(ActivityIndexer.class);
    private static final Set<String> KNOWN_ACTIONS =
            Arrays.stream(LoggedAction.values()).map(Enum::name).collect(Collectors.toUnmodifiableSet());

    private final Set<String> reported = ConcurrentHashMap.newKeySet();
    private final SearchIndex index;
    private final ActivityEventParser parser;

    public ActivityIndexer(SearchIndex index, ActivityEventParser parser) {
        this.index = index;
        this.parser = parser;
    }

    @KafkaListener(topics = {KafkaTopics.USER_ACTIVITY, KafkaTopics.ACCESS_EVENTS, KafkaTopics.COMPLIANCE_VIOLATIONS})
    public void onEvent(String message) {
        IndexedEvent event = IndexedEvent.of(parser.parse(message));
        if (!KNOWN_ACTIONS.contains(event.action()) && reported.add(event.action())) {
            log.warn("Action {} is missing in LoggedAction, so nobody can ask about it", event.action());
        }
        index.call(client -> client.index(i -> i.index(SearchIndex.EVENTS).id(event.eventId()).document(event)));
    }
}
