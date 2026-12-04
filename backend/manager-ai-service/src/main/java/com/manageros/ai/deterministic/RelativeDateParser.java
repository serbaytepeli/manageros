package com.manageros.ai.deterministic;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rule-based parser for Turkish and English due-date expressions relative to "today". Vague expressions are
 * reported as ambiguous instead of being guessed.
 */
public final class RelativeDateParser {

    /** A parsed date expression. {@code date} is null when {@code ambiguous} is true. */
    public record Result(LocalDate date, String text, boolean ambiguous) {
    }

    private static final Map<String, Integer> MONTHS = Map.ofEntries(
            Map.entry("ocak", 1), Map.entry("subat", 2), Map.entry("mart", 3), Map.entry("nisan", 4),
            Map.entry("mayis", 5), Map.entry("haziran", 6), Map.entry("temmuz", 7), Map.entry("agustos", 8),
            Map.entry("eylul", 9), Map.entry("ekim", 10), Map.entry("kasim", 11), Map.entry("aralik", 12),
            Map.entry("january", 1), Map.entry("february", 2), Map.entry("march", 3), Map.entry("april", 4),
            Map.entry("may", 5), Map.entry("june", 6), Map.entry("july", 7), Map.entry("august", 8),
            Map.entry("september", 9), Map.entry("october", 10), Map.entry("november", 11), Map.entry("december", 12));

    private static final Map<String, DayOfWeek> DAYS = Map.ofEntries(
            Map.entry("pazartesi", DayOfWeek.MONDAY), Map.entry("sali", DayOfWeek.TUESDAY),
            Map.entry("carsamba", DayOfWeek.WEDNESDAY), Map.entry("persembe", DayOfWeek.THURSDAY),
            Map.entry("cumartesi", DayOfWeek.SATURDAY), Map.entry("cuma", DayOfWeek.FRIDAY),
            Map.entry("pazar", DayOfWeek.SUNDAY),
            Map.entry("monday", DayOfWeek.MONDAY), Map.entry("tuesday", DayOfWeek.TUESDAY),
            Map.entry("wednesday", DayOfWeek.WEDNESDAY), Map.entry("thursday", DayOfWeek.THURSDAY),
            Map.entry("friday", DayOfWeek.FRIDAY), Map.entry("saturday", DayOfWeek.SATURDAY),
            Map.entry("sunday", DayOfWeek.SUNDAY));

    private static final Map<String, Integer> NUMBER_WORDS = Map.ofEntries(
            Map.entry("bir", 1), Map.entry("iki", 2), Map.entry("uc", 3), Map.entry("dort", 4), Map.entry("bes", 5),
            Map.entry("alti", 6), Map.entry("yedi", 7), Map.entry("on", 10),
            Map.entry("one", 1), Map.entry("a", 1), Map.entry("two", 2), Map.entry("three", 3), Map.entry("four", 4),
            Map.entry("five", 5), Map.entry("six", 6), Map.entry("seven", 7), Map.entry("ten", 10));

    private static final String NUM = "(\\d{1,3}|bir|iki|uc|dort|bes|alti|yedi|on|one|a|two|three|four|five|six|seven|ten)";
    private static final String DAY_NAMES = "(pazartesi|sali|carsamba|persembe|cumartesi|cuma|pazar|monday|tuesday|wednesday|thursday|friday|saturday|sunday)";
    private static final String MONTH_NAMES = "(ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik|january|february|march|april|may|june|july|august|september|october|november|december)";

    private static final Pattern ISO = Pattern.compile("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b");
    private static final Pattern NUMERIC = Pattern.compile("\\b(\\d{1,2})[./](\\d{1,2})(?:[./](\\d{2,4}))?\\b");
    private static final Pattern DAY_MONTH = Pattern.compile("\\b(\\d{1,2})\\s+" + MONTH_NAMES + "(?:'?[a-z]*)?(?:\\s+(\\d{4}))?");
    private static final Pattern MONTH_DAY = Pattern.compile("\\b" + MONTH_NAMES + "\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b(?:,?\\s+(\\d{4}))?");
    private static final Pattern IN_DAYS = Pattern.compile("\\b" + NUM + "\\s+gun\\s+(sonra|icinde|icerisinde)|\\b(?:in|within)\\s+" + NUM + "\\s+days?\\b");
    private static final Pattern IN_WEEKS = Pattern.compile("\\b" + NUM + "\\s+hafta\\s+(sonra|icinde|icerisinde)|\\b(?:in|within)\\s+" + NUM + "\\s+weeks?\\b");
    private static final Pattern NEXT_WEEKDAY = Pattern.compile("\\b(haftaya|gelecek\\s+hafta|onumuzdeki\\s+hafta|next)\\s+" + DAY_NAMES);
    private static final Pattern WEEKDAY = Pattern.compile("\\b(?:this\\s+|by\\s+|on\\s+|bu\\s+)?" + DAY_NAMES + "(?:'?[a-z]*)?\\b");
    private static final Pattern TOMORROW = Pattern.compile("\\b(yarin|tomorrow)\\b");
    private static final Pattern DAY_AFTER = Pattern.compile("\\b(obur\\s*gun|ertesi\\s+gun|day\\s+after\\s+tomorrow)\\b");
    private static final Pattern TODAY = Pattern.compile("\\b(bugun|today|tonight|bu\\s+aksam|gun\\s+sonuna\\s+kadar|end\\s+of\\s+(the\\s+)?day)\\b");
    private static final Pattern END_OF_WEEK = Pattern.compile("\\b(hafta\\s+sonuna\\s+kadar|hafta\\s+bitmeden|bu\\s+hafta(\\s+icinde)?|end\\s+of\\s+(the\\s+|this\\s+)?week|this\\s+week)\\b");
    private static final Pattern END_OF_MONTH = Pattern.compile("\\b(ay\\s+sonu|ay\\s+sonuna\\s+kadar|ay\\s+bitmeden|end\\s+of\\s+(the\\s+|this\\s+)?month)\\b");
    private static final Pattern VAGUE = Pattern.compile("\\b(haftaya|gelecek\\s+hafta|onumuzdeki\\s+hafta|gelecek\\s+ay|onumuzdeki\\s+ay|yakinda|ileride|bir\\s+ara|en\\s+kisa\\s+surede|musait\\s+oldugumda|next\\s+week|next\\s+month|soon|sometime|later|at\\s+some\\s+point|asap|when\\s+possible)\\b");

    private RelativeDateParser() {
    }

    /** Parses the first due-date expression in {@code text}; returns null when there is none. */
    public static Result parse(String text, LocalDate today) {
        String s = Text.fold(text);
        Matcher m;
        if ((m = ISO.matcher(s)).find()) {
            LocalDate d = safeDate(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            return d == null ? new Result(null, m.group(), true) : new Result(d, m.group(), false);
        }
        if ((m = DAY_MONTH.matcher(s)).find()) {
            return explicit(Integer.parseInt(m.group(1)), MONTHS.get(m.group(2)), m.group(3), today, m.group());
        }
        if ((m = MONTH_DAY.matcher(s)).find()) {
            return explicit(Integer.parseInt(m.group(2)), MONTHS.get(m.group(1)), m.group(3), today, m.group());
        }
        if ((m = NUMERIC.matcher(s)).find()) {
            return explicit(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), m.group(3), today, m.group());
        }
        if ((m = DAY_AFTER.matcher(s)).find()) {
            return new Result(today.plusDays(2), m.group(), false);
        }
        if ((m = TOMORROW.matcher(s)).find()) {
            return new Result(today.plusDays(1), m.group(), false);
        }
        if ((m = IN_DAYS.matcher(s)).find()) {
            int n = number(m.group(1) != null ? m.group(1) : m.group(3));
            return new Result(today.plusDays(n), m.group(), false);
        }
        if ((m = IN_WEEKS.matcher(s)).find()) {
            int n = number(m.group(1) != null ? m.group(1) : m.group(3));
            return new Result(today.plusWeeks(n), m.group(), false);
        }
        if ((m = NEXT_WEEKDAY.matcher(s)).find()) {
            DayOfWeek dow = DAYS.get(m.group(2));
            LocalDate nextWeekMonday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY));
            return new Result(nextWeekMonday.with(TemporalAdjusters.nextOrSame(dow)), m.group(), false);
        }
        if ((m = END_OF_MONTH.matcher(s)).find()) {
            return new Result(today.with(TemporalAdjusters.lastDayOfMonth()), m.group(), false);
        }
        if ((m = END_OF_WEEK.matcher(s)).find()) {
            LocalDate friday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY));
            return new Result(friday, m.group(), false);
        }
        if ((m = VAGUE.matcher(s)).find()) {
            return new Result(null, m.group(), true);
        }
        if ((m = TODAY.matcher(s)).find()) {
            return new Result(today, m.group(), false);
        }
        if ((m = WEEKDAY.matcher(s)).find()) {
            DayOfWeek dow = DAYS.get(m.group(1));
            if (dow == today.getDayOfWeek()) {
                // "Friday" said on a Friday could mean today or next week: ask instead of guessing.
                return new Result(null, m.group(), true);
            }
            return new Result(today.with(TemporalAdjusters.next(dow)), m.group(), false);
        }
        return null;
    }

    private static Result explicit(int day, Integer month, String yearText, LocalDate today, String matched) {
        if (month == null) {
            return new Result(null, matched, true);
        }
        if (yearText != null) {
            int year = Integer.parseInt(yearText);
            if (year < 100) {
                year += 2000;
            }
            LocalDate d = safeDate(year, month, day);
            return d == null ? new Result(null, matched, true) : new Result(d, matched, false);
        }
        LocalDate d = safeDate(today.getYear(), month, day);
        if (d == null) {
            return new Result(null, matched, true);
        }
        if (d.isBefore(today.minusDays(30))) {
            d = safeDate(today.getYear() + 1, month, day);
        }
        return d == null ? new Result(null, matched, true) : new Result(d, matched, false);
    }

    private static LocalDate safeDate(int y, int m, int d) {
        try {
            return LocalDate.of(y, m, d);
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    private static int number(String token) {
        if (token == null) {
            return 1;
        }
        Integer w = NUMBER_WORDS.get(token);
        if (w != null) {
            return w;
        }
        try {
            return Math.min(Integer.parseInt(token), 365);
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** Visible for tests. */
    static List<String> knownMonthNames() {
        return List.copyOf(MONTHS.keySet());
    }
}
