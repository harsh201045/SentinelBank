package com.sentinelbank.ai.search;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

/**
 * Ready-made dates for the AI. Language models are bad at calendars: asked for "this week" on a
 * Thursday, one started on Wednesday, and events were silently missing from the answer.
 */
final class CalendarDates {

    private CalendarDates() {
    }

    static String describe(LocalDate today) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate month = today.withDayOfMonth(1);
        StringBuilder text = new StringBuilder("Periods (from, to):\n");
        period(text, "today", today, today.plusDays(1));
        period(text, "yesterday", today.minusDays(1), today);
        period(text, "this week", monday, monday.plusWeeks(1));
        period(text, "last week", monday.minusWeeks(1), monday);
        period(text, "last 7 days", today.minusDays(6), today.plusDays(1));
        period(text, "this month", month, month.plusMonths(1));
        period(text, "last month", month.minusMonths(1), month);
        for (int days = 0; days < 7; days++) {
            LocalDate day = today.minusDays(days);
            period(text, "the latest " + day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH), day, day.plusDays(1));
        }
        return text.toString();
    }

    private static void period(StringBuilder text, String name, LocalDate from, LocalDate to) {
        text.append("- ").append(name).append(": ").append(from).append("T00:00, ").append(to).append("T00:00\n");
    }
}
