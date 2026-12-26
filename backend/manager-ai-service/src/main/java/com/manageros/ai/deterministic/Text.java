package com.manageros.ai.deterministic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Small text helpers shared by the deterministic engine. */
final class Text {

    private static final Locale TR = Locale.forLanguageTag("tr");
    private static final Pattern SENTENCE_SPLIT = Pattern.compile("(?<=[.!?…])\\s+|\\s*;\\s*|\\R+");

    private Text() {
    }

    /** Lower-cases (Turkish-aware) and folds Turkish letters to ASCII so keyword matching is robust. */
    static String fold(String s) {
        if (s == null) {
            return "";
        }
        String lower = s.replace('I', 'ı').replace('İ', 'i').toLowerCase(TR);
        StringBuilder sb = new StringBuilder(lower.length());
        for (char c : lower.toCharArray()) {
            sb.append(switch (c) {
                case 'ı' -> 'i';
                case 'ş' -> 's';
                case 'ğ' -> 'g';
                case 'ü' -> 'u';
                case 'ö' -> 'o';
                case 'ç' -> 'c';
                case 'â', 'à', 'á' -> 'a';
                case 'î' -> 'i';
                case 'û' -> 'u';
                case '’', '‘' -> '\'';
                default -> c;
            });
        }
        return sb.toString();
    }

    /** True when any keyword occurs at a word start in the folded text (suffixes are allowed). */
    static boolean hasAny(String folded, Collection<String> keywords) {
        for (String k : keywords) {
            if (hasWordPrefix(folded, fold(k))) {
                return true;
            }
        }
        return false;
    }

    static boolean hasWordPrefix(String folded, String keyword) {
        int from = 0;
        while (true) {
            int i = folded.indexOf(keyword, from);
            if (i < 0) {
                return false;
            }
            if (i == 0 || !Character.isLetterOrDigit(folded.charAt(i - 1))) {
                return true;
            }
            from = i + 1;
        }
    }

    static List<String> sentences(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        for (String part : SENTENCE_SPLIT.split(text.trim())) {
            String t = part.strip();
            // List markers ("- ", "• ", "1. ", "2) "), but not a leading day number ("15 Ocak'a kadar").
            t = t.replaceFirst("^(?:[-*•]+|\\d{1,2}[.)])\\s*(?=\\p{L})", "");
            if (t.length() >= 3) {
                out.add(t);
            }
        }
        return out;
    }

    static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        return s.substring(0, 1).toUpperCase(TR) + s.substring(1);
    }

    static String truncate(String s, int max) {
        if (s == null || s.length() <= max) {
            return s;
        }
        int cut = s.lastIndexOf(' ', max - 1);
        return (cut > max / 2 ? s.substring(0, cut) : s.substring(0, max - 1)) + "…";
    }

    static String ensurePeriod(String s) {
        if (s == null || s.isBlank()) {
            return s;
        }
        String t = s.strip();
        char last = t.charAt(t.length() - 1);
        return (last == '.' || last == '!' || last == '?' || last == ':' || last == '…') ? t : t + ".";
    }

    static String bullets(Collection<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append("- ").append(l);
        }
        return sb.toString();
    }
}
