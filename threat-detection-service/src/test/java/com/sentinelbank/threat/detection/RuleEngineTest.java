package com.sentinelbank.threat.detection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.threat.config.ThreatProperties;

class RuleEngineTest {

    private final ActivityRepository activity = mock(ActivityRepository.class);
    private final RuleEngine engine = new RuleEngine(activity, new ThreatProperties(ZoneId.of("Asia/Kolkata"),
            LocalTime.of(7, 0), LocalTime.of(21, 0), 50, 80, Duration.ofHours(4)));

    /** Office hours are in Indian time, events are in UTC (5:30 behind). */
    @ParameterizedTest
    @CsvSource({
            "2026-12-24T01:29:59Z, true",   // 06:59:59
            "2026-12-24T01:30:00Z, false",  // 07:00
            "2026-12-24T15:29:59Z, false",  // 20:59:59
            "2026-12-24T15:30:00Z, true",   // 21:00
            "2026-12-24T20:15:00Z, true"    // 01:45, the example from the design
    })
    void oddHours(Instant time, boolean fires) {
        assertThat(rules(event("VIEW_ACCOUNT", time)).contains("ODD_HOURS")).isEqualTo(fires);
    }

    @Test
    void aMassDownloadAtNightGivesTheMaximumScore() {
        when(activity.recordsViewed(anyString(), any(), any())).thenReturn(3000);
        when(activity.usualDailyVolume(anyString(), any())).thenReturn(new ActivityRepository.DailyVolume(0, 0));

        List<RiskSignal> fired = engine.evaluate(event("LIST_CUSTOMERS", Instant.parse("2026-12-24T20:15:00Z")), Instant.EPOCH);

        assertThat(fired).extracting(RiskSignal::rule).containsExactly("BULK_ACCESS", "MASS_DOWNLOAD", "ODD_HOURS");
        assertThat(fired.stream().mapToInt(RiskSignal::points).sum()).isGreaterThan(100);
    }

    @Test
    void aRuleInItsCooldownStaysQuiet() {
        when(activity.firedSince(anyString(), any(), any())).thenReturn(true);
        assertThat(rules(event("RATE_LIMITED", Instant.parse("2026-12-24T20:15:00Z")))).isEmpty();
    }

    private List<String> rules(UserActivityEvent event) {
        return engine.evaluate(event, Instant.EPOCH).stream().map(RiskSignal::rule).toList();
    }

    private static UserActivityEvent event(String action, Instant time) {
        return new UserActivityEvent(UUID.randomUUID(), "test", time, null, null, "ravi.teller", action, "account",
                "SB10010001", "MUMBAI", "SUCCESS", Map.of());
    }
}
