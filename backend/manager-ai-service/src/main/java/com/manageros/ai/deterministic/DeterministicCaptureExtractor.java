package com.manageros.ai.deterministic;

import com.manageros.ai.api.Contracts;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rule-based Smart Capture: splits free text into sentences and proposes one record per sentence. It is
 * intentionally conservative: uncertain employees and dates are left for the manager to clarify.
 */
public final class DeterministicCaptureExtractor {

    private static final Pattern ALIAS = Pattern.compile("\\bEMPLOYEE_[A-Z]{1,3}\\b");
    private static final Pattern AMBIGUOUS = Pattern.compile("\\bAMBIGUOUS_PERSON_\\d+\\b");
    private static final Pattern NAME_WITH_SUFFIX = Pattern.compile("\\b([A-ZÇĞİÖŞÜ][a-zçğıöşü]{2,})['’][a-zçğıöşü]{1,6}\\b");
    private static final Pattern TICKET = Pattern.compile("\\b([A-Z][A-Z0-9]{1,9}-\\d{1,6})\\b");
    private static final Pattern NAMED_PROJECT = Pattern.compile("\\b([A-ZÇĞİÖŞÜ][\\wçğıöşü]{1,40})\\s+(?:projesi|projesini|projesinde|projesinin|project)\\b");
    private static final Set<String> NOT_NAMES = Set.of("Türkiye", "İstanbul", "Ankara", "İzmir", "Pazartesi", "Salı",
            "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar", "Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran",
            "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık", "Jira", "Confluence", "Teams", "Slack", "Excel");

    private DeterministicCaptureExtractor() {
    }

    public static List<Contracts.ProposedRecord> extract(Contracts.CaptureRequest request) {
        LocalDate today = request.today();
        Set<String> roster = new LinkedHashSet<>();
        request.teamOrEmpty().forEach(r -> roster.add(r.alias()));
        List<Contracts.ProposedRecord> out = new ArrayList<>();
        for (String sentence : Text.sentences(request.text())) {
            Matcher modifier = Lexicon.MODIFIER_ONLY.matcher(Text.fold(sentence).strip());
            if (modifier.matches() && !out.isEmpty()) {
                // "Kritik bir konu." qualifies the previous record instead of becoming a record of its own.
                out.set(out.size() - 1, withPriority(out.get(out.size() - 1), priorityOf(Text.fold(sentence))));
                continue;
            }
            out.add(classify(sentence, today, roster, request, out.isEmpty() ? null : out.get(out.size() - 1)));
            if (out.size() >= 25) {
                break;
            }
        }
        return out;
    }

    static Contracts.ProposedRecord classify(String sentence, LocalDate today, Set<String> roster,
                                             Contracts.CaptureRequest request) {
        return classify(sentence, today, roster, request, null);
    }

    static Contracts.ProposedRecord classify(String sentence, LocalDate today, Set<String> roster,
                                             Contracts.CaptureRequest request, Contracts.ProposedRecord previous) {
        List<String> clarifications = new ArrayList<>();
        String alias = null;
        Matcher am = ALIAS.matcher(sentence);
        while (am.find()) {
            if (roster.contains(am.group())) {
                alias = am.group();
                break;
            }
        }
        boolean ambiguousPerson = AMBIGUOUS.matcher(sentence).find();
        String mention = null;
        int[] mentionRange = null;
        if (alias == null && !ambiguousPerson) {
            Matcher nm = NAME_WITH_SUFFIX.matcher(sentence);
            while (nm.find()) {
                if (!NOT_NAMES.contains(nm.group(1))) {
                    mention = nm.group(1);
                    mentionRange = new int[] {nm.start(), nm.end()};
                    break;
                }
            }
        }
        // An explicit reminder request is its own clause; it must not be read as the due date or the title.
        ReminderParser.Reminder reminder = ReminderParser.parse(sentence, today);
        String body = reminder == null ? sentence : blank(sentence, reminder.start(), reminder.end());
        String f = Text.fold(body);
        RelativeDateParser.Result date = RelativeDateParser.parse(body, today);
        boolean forwardDate = date != null && (date.ambiguous() || date.date().isAfter(today));
        String withoutDate = date == null || date.start() < 0 ? body : blank(body, date.start(), date.end());

        // A deadline is a future date, or any date introduced by "kadar" ("bugüne kadar").
        boolean deadline = forwardDate || (date != null && Text.hasAny(f, List.of("kadar", "until", "by ")));
        IntentClassifier.Result intent = IntentClassifier.classify(Text.fold(sentence), deadline, reminder != null);
        boolean person = alias != null || ambiguousPerson || mention != null;

        boolean positive = Text.hasAny(f, Lexicon.POSITIVE) || intent.signals().contains("praise");
        boolean development = Text.hasAny(f, Lexicon.DEVELOPMENT) || intent.signals().contains("behaviour-change")
                || intent.signals().contains("development-feedback");
        boolean negative = development || Text.hasAny(f, Lexicon.NEGATIVE);
        boolean followUpWords = Text.hasAny(f, Lexicon.FOLLOW_UP) || reminder != null;
        boolean explicitAchievement = Text.hasAny(f, Lexicon.ACHIEVEMENT_EXPLICIT) || Lexicon.ACHIEVEMENT_NOUN.matcher(f).find();
        // Praise of a named person ("X başarılı bir analiz yaptı") is an observation, not a team achievement,
        // unless the note explicitly asks to record it as an achievement.
        boolean impliedAchievement = Text.hasAny(f, Lexicon.ACHIEVEMENT)
                && !(person && intent.intent() != IntentClassifier.Intent.TASK);
        List<Contracts.FollowUpRef> refs = request.followUpsOrEmpty();
        FollowUpMatcher.Match target = null;
        if (!explicitAchievement && !refs.isEmpty() && (Text.hasAny(f, Lexicon.RESCHEDULE) || Text.hasAny(f, Lexicon.COMPLETION))) {
            target = FollowUpMatcher.match(withoutDate, alias, refs);
        }
        String type;
        double confidence;
        if (!explicitAchievement && Text.hasAny(f, Lexicon.RESCHEDULE) && date != null) {
            type = "RESCHEDULE_FOLLOW_UP";
            confidence = target != null && target.found() ? 0.85 : 0.5;
        } else if (!explicitAchievement && target != null && (target.found() || target.ambiguous())) {
            type = "COMPLETE_FOLLOW_UP";
            confidence = target.found() ? 0.85 : 0.6;
        } else if (Text.hasAny(f, Lexicon.MEETING)) {
            type = "MEETING_NOTE";
            confidence = 0.7;
        } else if (Text.hasAny(f, Lexicon.AGENDA) || (alias == null && Text.hasAny(f, Lexicon.INCIDENT) && !forwardDate)) {
            type = "AGENDA_ITEM";
            confidence = Text.hasAny(f, Lexicon.AGENDA) ? 0.75 : 0.55;
        } else if (Text.hasAny(f, Lexicon.IDEA)) {
            type = "STRATEGIC_IDEA";
            confidence = 0.65;
        } else if ((explicitAchievement || impliedAchievement) && !forwardDate) {
            type = "ACHIEVEMENT";
            confidence = explicitAchievement ? 0.8 : 0.65;
        } else if (person && intent.intent() == IntentClassifier.Intent.TASK) {
            // Assignment, follow-up, waiting, reminder or a directive about a deliverable: a task. The person's
            // name plays no part in this decision (IntentClassifier only sees aliases).
            type = "FOLLOW_UP";
            confidence = deadline || reminder != null ? 0.85 : 0.75;
        } else if (person && intent.intent() == IntentClassifier.Intent.OBSERVATION) {
            type = "OBSERVATION";
            confidence = 0.75;
        } else if (person) {
            // Neither reading is clearly supported ("Ahmet ithalat raporu."): propose the more likely one, but
            // ask the manager to choose before anything can be saved.
            type = intent.taskScore() > intent.observationScore() ? "FOLLOW_UP"
                    : intent.observationScore() > intent.taskScore() ? "OBSERVATION"
                    : followUpWords || forwardDate ? "FOLLOW_UP" : "OBSERVATION";
            confidence = 0.45;
            clarifications.add("INTENT_UNCLEAR");
        } else if (followUpWords || forwardDate || intent.intent() == IntentClassifier.Intent.TASK) {
            type = "FOLLOW_UP";
            confidence = followUpWords && forwardDate ? 0.8 : 0.6;
        } else {
            type = "FOLLOW_UP";
            confidence = 0.35;
        }

        String sentiment = null;
        List<String> competencyKeys = List.of();
        if ("OBSERVATION".equals(type) || "MEETING_NOTE".equals(type)) {
            sentiment = positive && !negative ? "POSITIVE" : negative && !positive ? "NEGATIVE" : "NEUTRAL";
            competencyKeys = competencies(f, request.competenciesOrEmpty());
        }
        String priority = priorityOf(f);
        String project = null;
        Matcher pm = TICKET.matcher(sentence);
        if (pm.find() && !pm.group(1).startsWith("EMPLOYEE")) {
            project = pm.group(1);
        } else if ((pm = NAMED_PROJECT.matcher(sentence)).find()) {
            project = pm.group(1);
        }
        List<String> impact = "ACHIEVEMENT".equals(type) ? matchCategories(f, Lexicon.IMPACT) : List.of();
        String agendaKey = null;
        if ("AGENDA_ITEM".equals(type)) {
            agendaKey = agendaCategory(f, request.categoriesOrEmpty());
        }
        String horizon = null;
        if ("STRATEGIC_IDEA".equals(type)) {
            horizon = Text.hasAny(f, Lexicon.SHORT_HORIZON) ? "THREE_TO_SIX_MONTHS"
                    : Text.hasAny(f, Lexicon.LONG_HORIZON) ? "ONE_TO_THREE_YEARS" : "ONE_YEAR";
        }
        boolean usesDate = "FOLLOW_UP".equals(type) || "AGENDA_ITEM".equals(type) || "RESCHEDULE_FOLLOW_UP".equals(type);
        LocalDate due = usesDate && date != null && !date.ambiguous() ? date.date() : null;
        String dueText = usesDate && date != null ? date.text() : null;
        boolean dateAmbiguous = usesDate && date != null && date.ambiguous();

        String title;
        String description = sentence.length() > 120 ? sentence : null;
        String targetKey = null;
        List<String> candidates = List.of();
        if ("COMPLETE_FOLLOW_UP".equals(type) || "RESCHEDULE_FOLLOW_UP".equals(type)) {
            title = Text.capitalize(Text.truncate(clean(sentence), 120));
            if (target != null && target.found()) {
                targetKey = target.key();
            } else if (target != null && target.ambiguous()) {
                candidates = target.candidates();
                clarifications.add("AMBIGUOUS_FOLLOW_UP");
            } else {
                clarifications.add("FOLLOW_UP_NOT_FOUND");
            }
        } else if ("FOLLOW_UP".equals(type)) {
            List<int[]> ranges = new ArrayList<>();
            if (reminder != null) {
                ranges.add(new int[] {reminder.start(), reminder.end()});
            }
            if (date != null && date.start() >= 0) {
                ranges.add(new int[] {date.start(), date.end()});
            }
            if (mentionRange != null) {
                ranges.add(mentionRange);
            }
            title = Text.truncate(TaskTitle.from(sentence, ranges), 120);
            if (title.isBlank()) {
                clarifications.add("TITLE_REQUIRED");
            }
        } else if ("AGENDA_ITEM".equals(type) && THIS_TOPIC.matcher(f).find()) {
            // "Bu konuyu ... ekle": the topic must come from the same note, otherwise ask.
            if (previous != null && previous.title() != null && !previous.title().isBlank()) {
                title = previous.title();
                description = previous.sourceText();
                if (alias == null) {
                    alias = previous.employeeAlias();
                }
            } else {
                title = "";
                clarifications.add("CONTEXT_REQUIRED");
            }
        } else {
            title = Text.capitalize(Text.truncate(clean(stripCommand(sentence)), 120));
        }

        LocalDate reminderDate = null;
        String reminderTime = null;
        String reminderText = null;
        if (reminder != null && ("FOLLOW_UP".equals(type) || "RESCHEDULE_FOLLOW_UP".equals(type))) {
            reminderText = reminder.text();
            if (reminder.timeMissing()) {
                // Keep the day that was asked for; the manager adds the time or drops the reminder explicitly.
                reminderDate = reminder.date();
                clarifications.add("REMINDER_TIME_REQUIRED");
            } else if (reminder.dateMissing()) {
                clarifications.add("AMBIGUOUS_REMINDER");
            } else {
                reminderDate = reminder.date();
                reminderTime = reminder.time().toString();
            }
        }
        return new Contracts.ProposedRecord(type, sentence, title, description, alias, mention, sentiment,
                competencyKeys, due, dueText, dateAmbiguous, priority, project, impact, agendaKey, horizon,
                Math.round(confidence * 100) / 100.0, List.copyOf(clarifications), reminderDate, reminderTime,
                reminderText, targetKey, candidates);
    }

    private static final Pattern THIS_TOPIC = Pattern.compile("\\b(bu\\s+konu\\p{L}*|bunu|this\\s+(topic|issue|item)|this)\\b");
    private static final Pattern COMMAND_CLAUSE = Pattern.compile(",\\s*(?:bunu|bu\\s+konuyu|this)?\\s*[^,]*\\b(?:ekle|kaydet|not\\s+al|add|record|save)\\p{L}*\\s*[.!]*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** "SWIFT projesini zamanında tamamladık, bunu başarılarımıza ekle" → "SWIFT projesini zamanında tamamladık". */
    private static String stripCommand(String sentence) {
        String stripped = COMMAND_CLAUSE.matcher(sentence).replaceFirst("");
        return stripped.isBlank() ? sentence : stripped;
    }

    private static String clean(String sentence) {
        return sentence.replaceAll("\\s+", " ").replaceAll("[.!]+$", "").strip();
    }

    private static String blank(String s, int start, int end) {
        return s.substring(0, start) + " ".repeat(end - start) + s.substring(end);
    }

    private static String priorityOf(String folded) {
        return Text.hasAny(folded, Lexicon.CRITICAL_PRIORITY) ? "CRITICAL"
                : Text.hasAny(folded, Lexicon.HIGH_PRIORITY) ? "HIGH" : "NORMAL";
    }

    private static Contracts.ProposedRecord withPriority(Contracts.ProposedRecord r, String priority) {
        String merged = rank(priority) > rank(r.priority()) ? priority : r.priority();
        return new Contracts.ProposedRecord(r.type(), r.sourceText(), r.title(), r.description(), r.employeeAlias(),
                r.employeeMention(), r.sentiment(), r.competencyKeys(), r.dueDate(), r.dueDateText(), r.dateAmbiguous(),
                merged, r.projectReference(), r.impactCategories(), r.agendaCategoryKey(), r.timeHorizon(),
                r.confidence(), r.clarifications(), r.reminderDate(), r.reminderTime(), r.reminderText(),
                r.targetFollowUpKey(), r.candidateFollowUpKeys());
    }

    private static int rank(String priority) {
        return "CRITICAL".equals(priority) ? 2 : "HIGH".equals(priority) ? 1 : 0;
    }

    static List<String> competencies(String folded, List<Contracts.LabelledKey> catalog) {
        List<String> keys = new ArrayList<>();
        for (Contracts.LabelledKey c : catalog) {
            String label = Text.fold(c.label());
            if (label.isBlank()) {
                continue;
            }
            boolean matched = folded.contains(label);
            if (!matched) {
                for (Map.Entry<List<String>, List<String>> e : Lexicon.COMPETENCY_TRIGGERS.entrySet()) {
                    boolean labelMatches = e.getKey().stream().anyMatch(label::contains);
                    if (labelMatches && Text.hasAny(folded, e.getValue())) {
                        matched = true;
                        break;
                    }
                }
            }
            if (matched) {
                keys.add(c.key());
            }
            if (keys.size() >= 4) {
                break;
            }
        }
        return keys;
    }

    private static List<String> matchCategories(String folded, Map<String, List<String>> map) {
        List<String> out = new ArrayList<>();
        map.forEach((code, words) -> {
            if (Text.hasAny(folded, words)) {
                out.add(code);
            }
        });
        return out.size() > 3 ? out.subList(0, 3) : out;
    }

    private static String agendaCategory(String folded, List<Contracts.LabelledKey> categories) {
        String code = "OTHER_TOPICS";
        for (Map.Entry<String, List<String>> e : Lexicon.AGENDA_CATEGORIES.entrySet()) {
            if (Text.hasAny(folded, e.getValue())) {
                code = e.getKey();
                break;
            }
        }
        String fallback = null;
        for (Contracts.LabelledKey c : categories) {
            if (code.equals(c.role())) {
                return c.key();
            }
            if ("OTHER_TOPICS".equals(c.role())) {
                fallback = c.key();
            }
        }
        return fallback;
    }
}
