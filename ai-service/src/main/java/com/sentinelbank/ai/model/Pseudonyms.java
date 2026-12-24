package com.sentinelbank.ai.model;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hides who and what a text is about before it leaves the bank, and puts it back into the answer:
 * "ravi.teller opened C1003" is sent as "EMPLOYEE_1 opened RECORD_1".
 *
 * One object per request. The same name always gets the same placeholder, so the model can still
 * tell that two events belong to the same person.
 *
 * It recognizes identifiers by their shape. A plain first name typed into a question is not recognized.
 */
public class Pseudonyms {

    private static final Pattern IDENTIFIER = Pattern.compile("""
            (?<IP>\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b|\\b(?:[0-9a-f]{0,4}:){3,7}[0-9a-f]{0,4}\\b)\
            |(?<EMPLOYEE>\\b[a-z0-9._+-]+@[a-z0-9.-]+\\b|\\b[a-z][a-z0-9_-]*(?:\\.[a-z0-9_-]+)+\\b)\
            |(?<RECORD>\\bTRF-[0-9a-f-]+\\b|\\b[a-z]{1,5}\\d{4,}[a-z]?\\b)\
            |(?<NUMBER>\\b\\d{4}[ -]\\d{4}[ -]\\d{4}\\b|\\b\\d{8,}\\b)""", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\b(?:IP|EMPLOYEE|RECORD|NUMBER)_\\d+\\b");

    private final Map<String, String> placeholders = new LinkedHashMap<>();
    private final Map<String, String> originals = new LinkedHashMap<>();
    private final Map<String, Integer> counters = new HashMap<>();

    public String hide(String text) {
        return IDENTIFIER.matcher(text).replaceAll(match -> placeholder(match.group(), kind((Matcher) match)));
    }

    public String restore(String text) {
        return PLACEHOLDER.matcher(text).replaceAll(match ->
                Matcher.quoteReplacement(originals.getOrDefault(match.group(), match.group())));
    }

    private String placeholder(String original, String kind) {
        return placeholders.computeIfAbsent(original, o -> {
            String placeholder = kind + "_" + counters.merge(kind, 1, Integer::sum);
            originals.put(placeholder, o);
            return placeholder;
        });
    }

    private static String kind(Matcher match) {
        for (String kind : new String[] {"IP", "EMPLOYEE", "RECORD"}) {
            if (match.group(kind) != null) {
                return kind;
            }
        }
        return "NUMBER";
    }
}
