package com.sentinelbank.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveSetOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;

import reactor.core.publisher.Mono;

class BlockedUserCheckerTest {

    @SuppressWarnings("unchecked")
    private final ReactiveSetOperations<String, String> set = mock(ReactiveSetOperations.class);
    private final ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
    private final BlockedUserChecker checker = new BlockedUserChecker(redis);

    @BeforeEach
    void setUp() {
        when(redis.opsForSet()).thenReturn(set);
    }

    @Test
    void whileRedisIsDownBlockedStaysBlockedAndOthersCanWork() {
        redisAnswers(Mono.just(true));
        assertThat(checker.isBlocked("ravi.teller").block()).isTrue();

        redisAnswers(Mono.error(new IllegalStateException("Redis down")));
        assertThat(checker.isBlocked("ravi.teller").block()).isTrue();
        assertThat(checker.isBlocked("anita.loans").block()).isFalse();
    }

    @Test
    void aRedisThatNeverAnswersDoesNotHangTheRequest() {
        redisAnswers(Mono.never());
        assertThat(checker.isBlocked("anita.loans").block()).isFalse();
    }

    @Test
    void unblockingWorksImmediately() {
        redisAnswers(Mono.just(true));
        checker.isBlocked("ravi.teller").block();
        redisAnswers(Mono.just(false));
        assertThat(checker.isBlocked("ravi.teller").block()).isFalse();
    }

    private void redisAnswers(Mono<Boolean> answer) {
        when(set.isMember(anyString(), anyString())).thenReturn(answer);
    }
}
