package com.sentinelbank.ai.search;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import com.sentinelbank.ai.model.JsonSchema;

/**
 * What the AI turns a question into. It never writes an Elasticsearch query itself: it fills in
 * this form, and LogSearch builds the query. So a question can never do more than filter.
 *
 * Every field is always there: an empty list, an empty text or ANY means "don't filter".
 */
public record LogQuery(
        boolean answerable,
        String interpretation,
        List<LoggedAction> actions,
        List<String> actors,
        List<String> resourceIds,
        List<String> branches,
        Outcome outcome,
        boolean vipOnly,
        String from,
        String to,
        String dailyFrom,
        String dailyTo) {

    public enum Outcome { ANY, SUCCESS, DENIED }

    static final JsonSchema SCHEMA = new JsonSchema("log_query", """
            {"type": "object", "additionalProperties": false,
             "required": ["answerable", "interpretation", "actions", "actors", "resourceIds", "branches", "outcome",
                          "vipOnly", "from", "to", "dailyFrom", "dailyTo"],
             "properties": {
              "answerable": {"type": "boolean", "description": "Can the question be answered with these filters on the activity log?"},
              "interpretation": {"type": "string", "description": "One sentence: how you understood the question. If not answerable: why not"},
              "actions": {"type": "array", "items": {"type": "string", "enum": [%s]}, "description": "Any of these actions. Empty: all"},
              "actors": {"type": "array", "items": {"type": "string"}, "description": "Any of these employees who did it. Empty: everyone"},
              "resourceIds": {"type": "array", "items": {"type": "string"}, "description": "Any of these customers, accounts, transfers or affected employees. Empty: all"},
              "branches": {"type": "array", "items": {"type": "string"}, "description": "Any of these branches, in capitals, e.g. MUMBAI. Empty: all"},
              "outcome": {"type": "string", "enum": ["ANY", "SUCCESS", "DENIED"], "description": "Only successful or only refused actions"},
              "vipOnly": {"type": "boolean", "description": "true: only VIP customers"},
              "from": {"type": "string", "description": "Start, Indian time, inclusive, e.g. 2026-12-21T00:00. Empty: no start"},
              "to": {"type": "string", "description": "End, Indian time, exclusive, e.g. 2026-12-28T00:00. Empty: no end"},
              "dailyFrom": {"type": "string", "description": "Only at this time of day or later, on every day, e.g. 22:00. Empty: no limit"},
              "dailyTo": {"type": "string", "description": "Only before this time of day. May be earlier than dailyFrom: 22:00 to 06:00 is the night. Empty: no limit"}
             }}""".formatted(Arrays.stream(LoggedAction.values()).map(action -> '"' + action.name() + '"')
            .collect(Collectors.joining(", "))));
}
