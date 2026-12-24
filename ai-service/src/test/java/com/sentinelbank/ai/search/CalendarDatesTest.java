package com.sentinelbank.ai.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class CalendarDatesTest {

    @Test
    void aThursday() {
        assertThat(CalendarDates.describe(LocalDate.parse("2026-12-24"))).contains(
                "- yesterday: 2026-12-23T00:00, 2026-12-24T00:00",
                "- this week: 2026-12-21T00:00, 2026-12-28T00:00",
                "- last week: 2026-12-14T00:00, 2026-12-21T00:00",
                "- last month: 2026-11-01T00:00, 2026-12-01T00:00",
                "- the latest Tuesday: 2026-12-22T00:00, 2026-12-23T00:00",
                "- the latest Friday: 2026-12-18T00:00, 2026-12-19T00:00");
    }

    @Test
    void weekStartsOnMondayAndCrossesTheYear() {
        assertThat(CalendarDates.describe(LocalDate.parse("2026-12-28"))).contains("- this week: 2026-12-28T00:00, 2027-01-04T00:00");
        assertThat(CalendarDates.describe(LocalDate.parse("2027-01-03"))).contains("- this week: 2026-12-28T00:00, 2027-01-04T00:00",
                "- last month: 2026-12-01T00:00, 2027-01-01T00:00");
    }
}
