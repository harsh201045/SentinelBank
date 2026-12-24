package com.sentinelbank.ai.search;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.sentinelbank.ai.AiExceptions.AiUnavailableException;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;

/** Turns a LogQuery into an Elasticsearch query and runs it. */
@Component
public class LogSearch {

    static final int MAX_EVENTS = 50;
    private static final int MAX_GROUPS = 20;

    /** The counts cover all matching events, the list only the newest 50. */
    public record Result(long total, Map<String, Long> byEmployee, Map<String, Long> byAction, List<IndexedEvent> events) {
    }

    private final SearchIndex index;

    public LogSearch(SearchIndex index) {
        this.index = index;
    }

    public Result search(LogQuery query) {
        List<Query> filters = filters(query);
        SearchResponse<IndexedEvent> response = index.call(client -> client.search(s -> s
                .index(SearchIndex.EVENTS)
                .query(q -> q.bool(b -> b.filter(filters)))
                .sort(o -> o.field(f -> f.field("timestamp").order(SortOrder.Desc)))
                .size(MAX_EVENTS)
                .trackTotalHits(t -> t.enabled(true))
                .aggregations("byEmployee", a -> a.terms(t -> t.field("actor").size(MAX_GROUPS)))
                .aggregations("byAction", a -> a.terms(t -> t.field("action").size(MAX_GROUPS))), IndexedEvent.class));
        return new Result(response.hits().total().value(), counts(response, "byEmployee"), counts(response, "byAction"),
                response.hits().hits().stream().map(Hit::source).filter(Objects::nonNull).toList());
    }

    private static Map<String, Long> counts(SearchResponse<IndexedEvent> response, String name) {
        Map<String, Long> counts = new LinkedHashMap<>();
        response.aggregations().get(name).sterms().buckets().array()
                .forEach(bucket -> counts.put(bucket.key().stringValue(), bucket.docCount()));
        return counts;
    }

    static List<Query> filters(LogQuery query) {
        List<Query> filters = new ArrayList<>();
        anyOf(filters, "action", query.actions().stream().map(Enum::name).toList());
        anyOf(filters, "actor", query.actors());
        anyOf(filters, "resourceId", query.resourceIds());
        anyOf(filters, "branch", query.branches());
        if (query.outcome() != LogQuery.Outcome.ANY) {
            anyOf(filters, "outcome", List.of(query.outcome().name()));
        }
        if (query.vipOnly()) {
            filters.add(Query.of(q -> q.term(t -> t.field("vip").value(true))));
        }
        try {
            given(query.from()).ifPresent(from -> filters.add(Query.of(q -> q.range(r -> r.date(d -> d.field("timestamp").gte(utc(from)))))));
            given(query.to()).ifPresent(to -> filters.add(Query.of(q -> q.range(r -> r.date(d -> d.field("timestamp").lt(utc(to)))))));
            timeOfDay(given(query.dailyFrom()), given(query.dailyTo())).ifPresent(filters::add);
        } catch (DateTimeException e) {
            throw new AiUnavailableException("The AI's answer contains an invalid time");
        }
        return filters;
    }

    private static Optional<String> given(String value) {
        return Optional.of(value).filter(v -> !v.isBlank());
    }

    private static void anyOf(List<Query> filters, String field, List<String> values) {
        if (!values.isEmpty()) {
            List<FieldValue> any = values.stream().map(FieldValue::of).toList();
            filters.add(Query.of(q -> q.terms(t -> t.field(field).terms(v -> v.value(any)))));
        }
    }

    private static Optional<Query> timeOfDay(Optional<String> dailyFrom, Optional<String> dailyTo) {
        if (dailyFrom.isEmpty() && dailyTo.isEmpty()) {
            return Optional.empty();
        }
        double from = dailyFrom.map(LogSearch::minute).orElse(0);
        int end = dailyTo.map(LogSearch::minute).orElse(0);
        double to = end == 0 ? 24 * 60 : end; // midnight as an end means the end of the day
        Query fromStart = Query.of(q -> q.range(r -> r.number(n -> n.field("minuteOfDay").gte(from))));
        Query untilEnd = Query.of(q -> q.range(r -> r.number(n -> n.field("minuteOfDay").lt(to))));
        return Optional.of(from < to
                ? Query.of(q -> q.bool(b -> b.filter(fromStart, untilEnd)))
                // Over midnight, e.g. 22:00 to 06:00: late in the evening OR early in the morning
                : Query.of(q -> q.bool(b -> b.should(fromStart, untilEnd).minimumShouldMatch("1"))));
    }

    private static int minute(String time) {
        return time.equals("24:00") ? 0 : IndexedEvent.minuteOf(LocalTime.parse(time));
    }

    private static String utc(String local) {
        return LocalDateTime.parse(local).atZone(IndexedEvent.ZONE).toInstant().toString();
    }
}
