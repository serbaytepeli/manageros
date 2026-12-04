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
    private static final Pattern NAMED_PROJECT = Pattern.compile("\\b([A-ZÇĞİÖŞÜ][\\wçğıöşü]{1,40})\\s+(?:projesi|projesinde|projesinin|project)\\b");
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
            out.add(classify(sentence, today, roster, request));
            if (out.size() >= 25) {
                break;
            }
        }
        return out;
    }

    static Contracts.ProposedRecord classify(String sentence, LocalDate today, Set<String> roster,
                                             Contracts.CaptureRequest request) {
        String f = Text.fold(sentence);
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
        if (alias == null && !ambiguousPerson) {
            Matcher nm = NAME_WITH_SUFFIX.matcher(sentence);
            while (nm.find()) {
                if (!NOT_NAMES.contains(nm.group(1))) {
                    mention = nm.group(1);
                    break;
                }
            }
        }
        RelativeDateParser.Result date = RelativeDateParser.parse(sentence, today);
        boolean forwardDate = date != null && (date.ambiguous() || date.date().isAfter(today));

        boolean positive = Text.hasAny(f, Lexicon.POSITIVE);
        boolean negative = Text.hasAny(f, Lexicon.NEGATIVE);
        boolean followUpWords = Text.hasAny(f, Lexicon.FOLLOW_UP);
        String type;
        double confidence;
        if (Text.hasAny(f, Lexicon.MEETING)) {
            type = "MEETING_NOTE";
            confidence = 0.7;
        } else if (Text.hasAny(f, Lexicon.AGENDA) || (alias == null && Text.hasAny(f, Lexicon.INCIDENT) && !forwardDate)) {
            type = "AGENDA_ITEM";
            confidence = Text.hasAny(f, Lexicon.AGENDA) ? 0.75 : 0.55;
        } else if (Text.hasAny(f, Lexicon.IDEA)) {
            type = "STRATEGIC_IDEA";
            confidence = 0.65;
        } else if (Text.hasAny(f, Lexicon.ACHIEVEMENT) && !forwardDate) {
            type = "ACHIEVEMENT";
            confidence = 0.65;
        } else if ((alias != null || ambiguousPerson) && (positive || negative) && !forwardDate) {
            // A judgement about a named person without a future date is an observation, even if it contains
            // words such as "review" or "deadline".
            type = "OBSERVATION";
            confidence = 0.7;
        } else if (followUpWords || forwardDate) {
            type = "FOLLOW_UP";
            confidence = followUpWords && forwardDate ? 0.8 : 0.6;
        } else if (alias != null || ambiguousPerson || mention != null) {
            type = "OBSERVATION";
            confidence = alias != null ? 0.65 : 0.45;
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
        String priority = Text.hasAny(f, Lexicon.CRITICAL_PRIORITY) ? "CRITICAL"
                : Text.hasAny(f, Lexicon.HIGH_PRIORITY) ? "HIGH" : "NORMAL";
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
        boolean usesDate = "FOLLOW_UP".equals(type) || "AGENDA_ITEM".equals(type);
        LocalDate due = usesDate && date != null && !date.ambiguous() ? date.date() : null;
        String dueText = usesDate && date != null ? date.text() : null;
        boolean dateAmbiguous = usesDate && date != null && date.ambiguous();

        String title = Text.capitalize(Text.truncate(sentence.replaceAll("\\s+", " ").replaceAll("[.!]+$", ""), 120));
        String description = sentence.length() > 120 ? sentence : null;
        return new Contracts.ProposedRecord(type, sentence, title, description, alias, mention, sentiment,
                competencyKeys, due, dueText, dateAmbiguous, priority, project, impact, agendaKey, horizon,
                Math.round(confidence * 100) / 100.0, List.of());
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
