package com.sentinelbank.ai.config;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.sentinelbank.ai.AiExceptions.TooManyQuestionsException;

/** Limits how many AI requests one person can cause per minute. Counted per instance of this service. */
@Component
public class QuestionLimit {

    private final Map<String, Deque<Instant>> recent = new ConcurrentHashMap<>();
    private final int perMinute;

    public QuestionLimit(AiProperties properties) {
        this.perMinute = properties.questionsPerMinute();
    }

    public void check(String username) {
        Instant now = Instant.now();
        recent.compute(username, (name, times) -> {
            Deque<Instant> kept = times != null ? times : new ArrayDeque<>();
            kept.removeIf(time -> time.isBefore(now.minus(Duration.ofMinutes(1))));
            if (kept.size() >= perMinute) {
                throw new TooManyQuestionsException();
            }
            kept.add(now);
            return kept;
        });
    }
}
