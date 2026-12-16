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

    /**
     * A parsed date expression. {@code date} is null when {@code ambiguous} is true. {@code start}/{@code end}
     * locate the expression in the input ({@link Text#fold} keeps string length, so the offsets are valid for
     * the original text too).
     */
    public record Result(LocalDate date, String text, boolean ambiguous, int start, int end) {

        public Result(LocalDate date, String text, boolean ambiguous) {
            this(date, text, ambiguous, -1, -1);
        }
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
    /** Case suffixes a Turkish weekday can carry ("cumaya", "pazartesiye", "perşembe'ye"); keeps "pazarlama" out. */
    private static final String DAY_SUFFIX = "(?:'?(?:ya|ye|a|e|yi|i|da|de|dan|den|ki|nin|si|leri|lari|s))?";
    private static final Pattern NEXT_WEEKDAY = Pattern.compile("\\b(haftaya|gelecek\\s+hafta|onumuzdeki\\s+hafta|next)\\s+" + DAY_NAMES + DAY_SUFFIX + "\\b");
    /** "gelecek pazartesi", "önümüzdeki cuma": the first such weekday after today. */
    private static final Pattern UPCOMING_WEEKDAY = Pattern.compile("\\b(gelecek|onumuzdeki)\\s+" + DAY_NAMES + DAY_SUFFIX + "\\b");
    private static final Pattern WEEKDAY = Pattern.compile("\\b(?:this\\s+|by\\s+|on\\s+|bu\\s+)?" + DAY_NAMES + DAY_SUFFIX + "\\b");
    /** "haftaya" on its own: one week from today ("haftaya teslim edelim"). */
    private static final Pattern IN_A_WEEK = Pattern.compile("\\b(haftaya)\\b");
    private static final Pattern TOMORROW = Pattern.compile("\\b(yarin(?:'?(?:a|i|dan|da|ki))?|tomorrow)\\b");
    private static final Pattern DAY_AFTER = Pattern.compile("\\b(obur\\s*gun|ertesi\\s+gun|day\\s+after\\s+tomorrow)\\b");
    private static final Pattern TODAY = Pattern.compile("\\b(bugun(?:'?(?:e|u|den|de|ku))?|today|tonight|bu\\s+aksam|gun\\s+sonuna\\s+kadar|end\\s+of\\s+(the\\s+)?day)\\b");
    private static final Pattern END_OF_WEEK = Pattern.compile("\\b(hafta\\s+sonuna\\s+kadar|hafta\\s+bitmeden|bu\\s+hafta(\\s+icinde)?|end\\s+of\\s+(the\\s+|this\\s+)?week|this\\s+week)\\b");
    private static final Pattern END_OF_MONTH = Pattern.compile("\\b(ay\\s+sonu|ay\\s+sonuna\\s+kadar|ay\\s+bitmeden|end\\s+of\\s+(the\\s+|this\\s+)?month)\\b");
    private static final Pattern VAGUE = Pattern.compile("\\b(gelecek\\s+hafta|onumuzdeki\\s+hafta|gelecek\\s+ay|onumuzdeki\\s+ay|yakinda|ileride|bir\\s+ara|en\\s+kisa\\s+surede|musait\\s+oldugumda|next\\s+week|next\\s+month|soon|sometime|later|at\\s+some\\s+point|asap|when\\s+possible)\\b");

    private RelativeDateParser() {
    }

    /** Parses the first due-date expression in {@code text}; returns null when there is none. */
    public static Result parse(String text, LocalDate today) {
        String s = Text.fold(text);
        Matcher m;
        if ((m = ISO.matcher(s)).find()) {
            LocalDate d = safeDate(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            return at(m, d, d == null);
        }
        if ((m = DAY_MONTH.matcher(s)).find()) {
            return explicit(Integer.parseInt(m.group(1)), MONTHS.get(m.group(2)), m.group(3), today, m);
        }
        if ((m = MONTH_DAY.matcher(s)).find()) {
            return explicit(Integer.parseInt(m.group(2)), MONTHS.get(m.group(1)), m.group(3), today, m);
        }
        if ((m = NUMERIC.matcher(s)).find()) {
            return explicit(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), m.group(3), today, m);
        }
        if ((m = DAY_AFTER.matcher(s)).find()) {
            return at(m, today.plusDays(2), false);
        }
        if ((m = TOMORROW.matcher(s)).find()) {
            return at(m, today.plusDays(1), false);
        }
        if ((m = IN_DAYS.matcher(s)).find()) {
            int n = number(m.group(1) != null ? m.group(1) : m.group(3));
            return at(m, today.plusDays(n), false);
        }
        if ((m = IN_WEEKS.matcher(s)).find()) {
            int n = number(m.group(1) != null ? m.group(1) : m.group(3));
            return at(m, today.plusWeeks(n), false);
        }
        if ((m = NEXT_WEEKDAY.matcher(s)).find()) {
            DayOfWeek dow = DAYS.get(m.group(2));
            LocalDate nextWeekMonday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY));
            return at(m, nextWeekMonday.with(TemporalAdjusters.nextOrSame(dow)), false);
        }
        if ((m = UPCOMING_WEEKDAY.matcher(s)).find()) {
            return at(m, today.with(TemporalAdjusters.next(DAYS.get(m.group(2)))), false);
        }
        if ((m = END_OF_MONTH.matcher(s)).find()) {
            return at(m, today.with(TemporalAdjusters.lastDayOfMonth()), false);
        }
        if ((m = END_OF_WEEK.matcher(s)).find()) {
            return at(m, today.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)), false);
        }
        if ((m = IN_A_WEEK.matcher(s)).find()) {
            return at(m, today.plusWeeks(1), false);
        }
        if ((m = VAGUE.matcher(s)).find()) {
            return at(m, null, true);
        }
        if ((m = TODAY.matcher(s)).find()) {
            return at(m, today, false);
        }
        if ((m = WEEKDAY.matcher(s)).find()) {
            // Nearest occurrence, today included: "cumaya kadar" said on a Friday means today.
            return at(m, today.with(TemporalAdjusters.nextOrSame(DAYS.get(m.group(1)))), false);
        }
        return null;
    }

    private static Result at(Matcher m, LocalDate date, boolean ambiguous) {
        return new Result(ambiguous ? null : date, m.group(), ambiguous || date == null, m.start(), m.end());
    }

    private static Result explicit(int day, Integer month, String yearText, LocalDate today, Matcher m) {
        if (month == null) {
            return at(m, null, true);
        }
        if (yearText != null) {
            int year = Integer.parseInt(yearText);
            if (year < 100) {
                year += 2000;
            }
            LocalDate d = safeDate(year, month, day);
            return at(m, d, d == null);
        }
        LocalDate d = safeDate(today.getYear(), month, day);
        if (d != null && d.isBefore(today.minusDays(30))) {
            d = safeDate(today.getYear() + 1, month, day);
        }
        return at(m, d, d == null);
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
