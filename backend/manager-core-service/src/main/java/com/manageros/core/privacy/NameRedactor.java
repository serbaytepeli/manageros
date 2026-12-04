package com.manageros.core.privacy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Removes a deleted person's names (with Turkish apostrophe suffixes) from free text. */
public final class NameRedactor {

    public static final String PLACEHOLDER = "[redacted]";

    private final List<Pattern> patterns = new ArrayList<>();

    public NameRedactor(List<String> names) {
        names.stream().filter(n -> n != null && n.trim().length() >= 2).map(String::trim).distinct()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .forEach(n -> patterns.add(Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(n)
                        + "(?:['’][\\p{L}]+)?(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)));
    }

    public String redact(String text) {
        if (text == null || patterns.isEmpty()) {
            return text;
        }
        String result = text;
        for (Pattern p : patterns) {
            result = p.matcher(result).replaceAll(Matcher.quoteReplacement(PLACEHOLDER));
        }
        return result;
    }

    public boolean mentions(String text) {
        return text != null && patterns.stream().anyMatch(p -> p.matcher(text).find());
    }
}
