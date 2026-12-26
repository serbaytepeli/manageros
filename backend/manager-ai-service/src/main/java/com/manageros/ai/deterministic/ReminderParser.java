package com.manageros.ai.deterministic;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds an explicit reminder request ("perşembe sabahı saat dokuzda bana hatırlat", "remind me on Thursday at
 * 9") and resolves it to a wall-clock date and time. A reminder time is never invented: when the manager asks
 * for a reminder without saying when, the result says so and the caller asks for clarification.
 */
public final class ReminderParser {

    /**
     * {@code start}/{@code end} delimit the reminder clause in the input so the caller can exclude it when it
     * looks for the due date and the task title.
     */
    public record Reminder(LocalDate date, LocalTime time, String text, boolean dateMissing, boolean timeMissing,
                           int start, int end) {

        public boolean complete() {
            return date != null && time != null;
        }
    }

    private static final Pattern TRIGGER = Pattern.compile("\\b(hatirlat\\p{L}*|remind\\p{L}*)");
    private static final String NUMBER_WORD = "on\\s*bir|on\\s*iki|bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on";
    private static final Map<String, Integer> NUMBERS = Map.ofEntries(Map.entry("bir", 1), Map.entry("iki", 2),
            Map.entry("uc", 3), Map.entry("dort", 4), Map.entry("bes", 5), Map.entry("alti", 6), Map.entry("yedi", 7),
            Map.entry("sekiz", 8), Map.entry("dokuz", 9), Map.entry("on", 10), Map.entry("onbir", 11),
            Map.entry("oniki", 12));
    private static final String LOCATIVE = "(?:'?(?:da|de|ta|te))";

    private static final Pattern CLOCK = Pattern.compile("\\b(\\d{1,2})[:.](\\d{2})\\b");
    private static final Pattern SAAT_DIGIT = Pattern.compile("\\bsaat\\s+(\\d{1,2})" + LOCATIVE + "?(\\s+bucuk\\p{L}*)?\\b");
    private static final Pattern SAAT_WORD = Pattern.compile("\\bsaat\\s+(" + NUMBER_WORD + ")" + LOCATIVE + "?(\\s+bucuk\\p{L}*)?\\b");
    private static final Pattern DIGIT_LOCATIVE = Pattern.compile("\\b(\\d{1,2})" + LOCATIVE + "(\\s+bucuk\\p{L}*)?\\b");
    private static final Pattern WORD_LOCATIVE = Pattern.compile("\\b(" + NUMBER_WORD + ")" + LOCATIVE + "\\b|\\b(" + NUMBER_WORD + ")\\s+bucuk\\p{L}*\\b");
    private static final Pattern ENGLISH = Pattern.compile("\\bat\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b");
    private static final Pattern EVENING = Pattern.compile("\\b(aksam\\p{L}*|ogleden\\s+sonra|ikindi\\p{L}*|pm|evening|afternoon)\\b");
    private static final Pattern NIGHT = Pattern.compile("\\b(gece\\p{L}*|night)\\b");
    private static final Pattern NOON = Pattern.compile("\\b(ogle\\p{L}*|noon)\\b");

    /** Words that may belong to a reminder clause ("perşembe sabahı saat dokuzda bana hatırlat"). */
    private static final Pattern CLAUSE_WORD = Pattern.compile("(?:bana|beni|bize|lutfen|saat|sabah\\p{L}*|aksam\\p{L}*"
            + "|ogle\\p{L}*|ogleden|sonra|ikindi\\p{L}*|gece\\p{L}*|yarin\\p{L}*|bugun\\p{L}*|obur|ertesi|gun|gunu|gune|gunun|bu"
            + "|pazartesi\\p{L}*|sali\\p{L}*|carsamba\\p{L}*|persembe\\p{L}*|cuma\\p{L}*|cumartesi\\p{L}*|pazar|pazara|pazari"
            + "|ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik|\\d{1,2}(?:[:.]\\d{2})?'?\\p{L}*"
            + "|(?:" + NUMBER_WORD.replace("\\s*", "") + ")(?:'?(?:da|de|ta|te))?|bucuk\\p{L}*|hatirlat\\p{L}*|remind\\p{L}*|me|us|on|at|in|the"
            + "|morning|evening|afternoon|tonight|tomorrow|today|am|pm|monday|tuesday|wednesday|thursday|friday|saturday|sunday)");

    /**
     * A word that names a day by itself. Walking backwards, a reminder clause takes at most one of them: in
     * unpunctuated dictation ("son gün cuma perşembe hatırlat") the earlier day belongs to the task, not to the
     * reminder.
     */
    private static final Pattern DAY_WORD = Pattern.compile("(?:pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar"
            + "|yarin|bugun|obur|ertesi|ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik"
            + "|monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|today)'?\\p{L}*");

    private ReminderParser() {
    }

    /** Returns null when the text does not ask for a reminder. */
    public static Reminder parse(String text, LocalDate today) {
        String folded = Text.fold(text);
        Matcher trigger = TRIGGER.matcher(folded);
        if (!trigger.find()) {
            return null;
        }
        int end = expand(folded, trigger.end(), 1, false);
        boolean dayAfterTrigger = hasDayWord(folded.substring(trigger.end(), end));
        int start = expand(folded, trigger.start(), -1, dayAfterTrigger);
        String clause = folded.substring(start, end);
        RelativeDateParser.Result date = RelativeDateParser.parse(clause, today);
        LocalTime time = time(clause);
        LocalDate resolved = date == null || date.ambiguous() ? null : date.date();
        return new Reminder(resolved, time, text.substring(start, end).strip(), resolved == null, time == null, start, end);
    }

    private static boolean hasDayWord(String part) {
        for (String w : part.split("[^\\p{L}\\d']+")) {
            if (!w.isEmpty() && DAY_WORD.matcher(w).matches()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Walks word by word from {@code from} in {@code direction} while the words belong to a reminder clause.
     * Walking backwards, a second day word ends the clause (see {@link #DAY_WORD}).
     */
    private static int expand(String s, int from, int direction, boolean daySeen) {
        int boundary = from;
        int i = from;
        boolean seen = daySeen;
        while (true) {
            if (direction < 0) {
                int j = i;
                while (j > 0 && s.charAt(j - 1) == ' ') {
                    j--;
                }
                if (j == 0 || !isWordChar(s.charAt(j - 1))) {
                    return boundary;
                }
                int k = j;
                while (k > 0 && isWordChar(s.charAt(k - 1))) {
                    k--;
                }
                String word = s.substring(k, j);
                if (!CLAUSE_WORD.matcher(word).matches()) {
                    return boundary;
                }
                if (DAY_WORD.matcher(word).matches()) {
                    if (seen) {
                        return boundary;
                    }
                    seen = true;
                }
                boundary = k;
                i = k;
            } else {
                int j = i;
                while (j < s.length() && s.charAt(j) == ' ') {
                    j++;
                }
                if (j >= s.length() || !isWordChar(s.charAt(j))) {
                    return boundary;
                }
                int k = j;
                while (k < s.length() && isWordChar(s.charAt(k))) {
                    k++;
                }
                if (!CLAUSE_WORD.matcher(s.substring(j, k)).matches()) {
                    return boundary;
                }
                boundary = k;
                i = k;
            }
        }
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '\'' || c == ':';
    }

    /**
     * Resolves a reminder expression that has already been isolated (e.g. by a language model): returns null
     * when the expression has no recognisable date and no recognisable time.
     */
    public static Reminder resolve(String expression, LocalDate today) {
        if (expression == null || expression.isBlank()) {
            return null;
        }
        String folded = Text.fold(expression);
        RelativeDateParser.Result date = RelativeDateParser.parse(folded, today);
        LocalTime time = time(folded);
        LocalDate resolved = date == null || date.ambiguous() ? null : date.date();
        return new Reminder(resolved, time, expression.strip(), resolved == null, time == null, 0, expression.length());
    }

    /** Resolves an explicit clock time in the (folded) clause, or null when none is given. */
    public static LocalTime time(String clause) {
        Integer hour = null;
        int minute = 0;
        Matcher m;
        if ((m = CLOCK.matcher(clause)).find()) {
            hour = Integer.parseInt(m.group(1));
            minute = Integer.parseInt(m.group(2));
        } else if ((m = ENGLISH.matcher(clause)).find()) {
            hour = Integer.parseInt(m.group(1));
            minute = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
            if ("pm".equals(m.group(3)) && hour < 12) {
                hour += 12;
            } else if ("am".equals(m.group(3)) && hour == 12) {
                hour = 0;
            }
        } else if ((m = SAAT_DIGIT.matcher(clause)).find() || (m = DIGIT_LOCATIVE.matcher(clause)).find()) {
            hour = Integer.parseInt(m.group(1));
            minute = m.group(2) != null ? 30 : 0;
        } else if ((m = SAAT_WORD.matcher(clause)).find()) {
            hour = NUMBERS.get(m.group(1).replaceAll("\\s+", ""));
            minute = m.group(2) != null ? 30 : 0;
        } else if ((m = WORD_LOCATIVE.matcher(clause)).find()) {
            String word = m.group(1) != null ? m.group(1) : m.group(2);
            hour = NUMBERS.get(word.replaceAll("\\s+", ""));
            minute = m.group(2) != null ? 30 : 0;
        } else if (NOON.matcher(clause).find()) {
            hour = 12;
        }
        if (hour == null) {
            return null;
        }
        if (hour < 12 && EVENING.matcher(clause).find()) {
            hour += 12;
        } else if (hour >= 6 && hour < 12 && NIGHT.matcher(clause).find()) {
            hour += 12;
        }
        if (hour > 23 || minute > 59) {
            return null;
        }
        return LocalTime.of(hour, minute);
    }
}
