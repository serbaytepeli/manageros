package com.manageros.ai.deterministic;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a note as a whole instead of sentence by sentence:
 * <ul>
 *   <li>A sentence that only adds a deadline, a reminder or a priority to the previous one ("Son gün olarak cumayı
 *       verdim.", "Perşembe günü bana hatırlat.", "Konu çok kritik.") is a <em>continuation</em> of that record,
 *       not a record of its own.</li>
 *   <li>One sentence that hands different things to different people ("Ahmet'e ithalat raporunu, Ayşe'ye SWIFT
 *       analizini atadım.") is split into one unit per person, each with the shared final verb.</li>
 * </ul>
 */
final class CaptureContext {

    /** What continuation sentences add to the record they follow. Any field may be null. */
    record Extras(RelativeDateParser.Result due, ReminderParser.Reminder reminder, String priority, List<String> texts) {

        static final Extras NONE = new Extras(null, null, null, List.of());

        boolean isEmpty() {
            return texts.isEmpty();
        }

        boolean schedules() {
            return due != null || reminder != null;
        }
    }

    private static final Pattern PERSON_TOKEN = Pattern.compile("\\[?\\b(EMPLOYEE_[A-Z]{1,3}|AMBIGUOUS_PERSON_\\d+)\\b]?");
    private static final Pattern SEPARATOR = Pattern.compile(",|;|\\s(?:ve|ayrica|ayrıca|and)\\s", Pattern.CASE_INSENSITIVE);
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\d']+");

    /**
     * Words that a continuation may contain besides the date, the reminder clause and the priority: they refer
     * back to the task or introduce the deadline ("bunu", "son gün olarak ... verdim", "teslim etsin").
     */
    private static final Set<String> CONTINUATION_WORDS = Set.of("son", "gun", "gunu", "gunun", "gune", "tarih", "tarihi",
            "tarihini", "tarihine", "olarak", "verdim", "verdik", "verelim", "ver", "verin", "verildi", "belirledim",
            "belirledik", "dedim", "soyledim", "teslim", "et", "etsin", "etsinler", "etmeli", "etmesi", "etmesini",
            "edecek", "edilsin", "edilmeli", "bu", "bunu", "onu", "o", "su", "sunu", "is", "isi", "isin", "isini", "gorev",
            "gorevi", "gorevin", "gorevini", "konu", "konusu", "konuyu", "de", "da", "ve", "ayrica", "lutfen", "icin",
            "kadar", "en", "gec", "olsun", "olmali", "cok", "kritik", "kritiktir", "acil", "acildir", "onemli",
            "onemlidir", "oncelik", "oncelikli", "onceligi", "yuksek", "bir", "bana", "beni", "bize", "gerekiyor",
            "gerek", "lazim", "deadline", "due", "by", "until", "the", "it", "this", "priority", "high", "very",
            "urgent", "important", "critical", "me", "us", "please", "also", "and", "make", "sure");
    /** Verb stems that only restate the task ("cumaya kadar bitirsin", "pazartesi teslim etsin"). */
    private static final List<String> CONTINUATION_STEMS = List.of("bitir", "tamamla", "hazirla", "yetistir",
            "sonuclandir", "gonder", "ilet", "kapat", "hatirlat", "remind", "finish", "complete", "deliver", "submit");
    private static final List<String> VERB_ENDINGS = List.of("dim", "dum", "tim", "tum", "dik", "duk", "tik", "tuk",
            "di", "du", "ti", "tu", "sin", "sun", "meli", "mali", "masi", "mesi", "yor", "ecek", "acak", "mis", "mus",
            "lim", "yin", "in", "un");

    private CaptureContext() {
    }

    /**
     * Splits a sentence that assigns separate things to separate people. Returns the sentence unchanged unless
     * every part has a person of its own and some content besides the person.
     */
    static List<String> splitByPerson(String sentence, Predicate<String> isTeamAlias) {
        List<int[]> people = new ArrayList<>();
        Matcher m = PERSON_TOKEN.matcher(sentence);
        Set<String> seen = new java.util.HashSet<>();
        while (m.find()) {
            String id = m.group(1);
            boolean known = id.startsWith("AMBIGUOUS_PERSON_") || isTeamAlias.test(id);
            if (known && seen.add(id)) {
                people.add(new int[] {m.start(), m.end()});
            }
        }
        if (people.size() < 2) {
            return List.of(sentence);
        }
        List<Integer> cuts = new ArrayList<>();
        for (int k = 1; k < people.size(); k++) {
            String between = sentence.substring(people.get(k - 1)[1], people.get(k)[0]);
            Matcher sep = SEPARATOR.matcher(between);
            int cut = -1;
            while (sep.find()) {
                cut = people.get(k - 1)[1] + sep.start();
            }
            if (cut < 0) {
                return List.of(sentence);
            }
            cuts.add(cut);
        }
        List<String> parts = new ArrayList<>();
        int from = 0;
        for (int cut : cuts) {
            parts.add(sentence.substring(from, cut));
            Matcher sep = SEPARATOR.matcher(sentence);
            sep.region(cut, sentence.length());
            from = sep.lookingAt() ? sep.end() : cut + 1;
        }
        parts.add(sentence.substring(from));
        for (String part : parts) {
            if (!hasContentBesidesPerson(part)) {
                return List.of(sentence);
            }
        }
        // The shared verb comes last in Turkish ("..., Ayşe'ye SWIFT analizini atadım."): give it to every part.
        String verb = lastWord(parts.get(parts.size() - 1));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i).strip().replaceAll("[.!?]+$", "").strip();
            if (i < parts.size() - 1 && verb != null && !endsWithVerb(part)) {
                part = part + " " + verb;
            }
            out.add(part + ".");
        }
        return out;
    }

    private static boolean hasContentBesidesPerson(String part) {
        String rest = PERSON_TOKEN.matcher(part).replaceAll(" ").replaceAll("^\\s*['’]\\p{L}*", " ");
        Matcher w = WORD.matcher(Text.fold(rest));
        while (w.find()) {
            String word = w.group().replaceAll("^'+", "");
            if (word.length() >= 2 && !Set.of("ve", "de", "da", "ile", "and").contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static String lastWord(String part) {
        Matcher w = WORD.matcher(part);
        String last = null;
        while (w.find()) {
            last = w.group();
        }
        return last;
    }

    private static boolean endsWithVerb(String part) {
        String last = lastWord(part);
        if (last == null) {
            return false;
        }
        String f = Text.fold(last);
        return f.length() >= 4 && VERB_ENDINGS.stream().anyMatch(f::endsWith);
    }

    /**
     * True when {@code sentence} names no person and, apart from a date, a reminder clause and priority words,
     * only refers back to the task.
     */
    static boolean isContinuation(String sentence, LocalDate today, Predicate<String> mentionsPerson) {
        if (mentionsPerson.test(sentence)) {
            return false;
        }
        String folded = Text.fold(sentence).strip();
        if (Lexicon.MODIFIER_ONLY.matcher(folded).matches()) {
            return true;
        }
        ReminderParser.Reminder reminder = ReminderParser.parse(sentence, today);
        String body = reminder == null ? sentence : blank(sentence, reminder.start(), reminder.end());
        RelativeDateParser.Result date = RelativeDateParser.parse(body, today);
        boolean priority = Text.hasAny(folded, Lexicon.CRITICAL_PRIORITY) || Text.hasAny(folded, Lexicon.HIGH_PRIORITY);
        if (reminder == null && date == null && !priority) {
            return false;
        }
        String rest = Text.fold(date == null || date.start() < 0 ? body : blank(body, date.start(), date.end()));
        return rest.isBlank() || onlyRefersBack(rest) || !WORD.matcher(rest).find();
    }

    /** True when every word of {@code folded} only refers back to a task or introduces its deadline. */
    static boolean onlyRefersBack(String folded) {
        Matcher w = WORD.matcher(folded);
        boolean any = false;
        while (w.find()) {
            String word = w.group().replaceAll("'", "");
            if (word.isEmpty()) {
                continue;
            }
            any = true;
            if (!CONTINUATION_WORDS.contains(word) && CONTINUATION_STEMS.stream().noneMatch(word::startsWith)) {
                return false;
            }
        }
        return any;
    }

    /** Collects the deadline, reminder and priority from continuation sentences (the first date and reminder win). */
    static Extras extras(List<String> continuations, LocalDate today) {
        if (continuations.isEmpty()) {
            return Extras.NONE;
        }
        RelativeDateParser.Result due = null;
        ReminderParser.Reminder reminder = null;
        String priority = null;
        for (String c : continuations) {
            ReminderParser.Reminder r = ReminderParser.parse(c, today);
            if (reminder == null) {
                reminder = r;
            }
            String body = r == null ? c : blank(c, r.start(), r.end());
            RelativeDateParser.Result d = RelativeDateParser.parse(body, today);
            if (due == null && d != null) {
                due = new RelativeDateParser.Result(d.date(), d.text(), d.ambiguous());
            }
            String p = DeterministicCaptureExtractor.priorityOf(Text.fold(c));
            if (DeterministicCaptureExtractor.rank(p) > DeterministicCaptureExtractor.rank(priority)) {
                priority = p;
            }
        }
        if (reminder != null) {
            // Offsets referred to the continuation sentence; the record keeps only the resolved values.
            reminder = new ReminderParser.Reminder(reminder.date(), reminder.time(), reminder.text(),
                    reminder.dateMissing(), reminder.timeMissing(), -1, -1);
        }
        return new Extras(due, reminder, priority, List.copyOf(continuations));
    }

    static String blank(String s, int start, int end) {
        return s.substring(0, start) + " ".repeat(end - start) + s.substring(end);
    }
}
