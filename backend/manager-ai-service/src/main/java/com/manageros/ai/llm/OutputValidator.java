package com.manageros.ai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.manageros.ai.api.Contracts;
import com.manageros.ai.error.AiServiceException;
import com.manageros.ai.provider.ReportBlueprints;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validates and normalises model output against the request. Anything the model was not allowed to produce
 * (unknown aliases, catalogue keys, references or sections) is removed or rejected, never passed through.
 */
public final class OutputValidator {

    private static final Set<String> TYPES = Set.of("OBSERVATION", "FOLLOW_UP", "AGENDA_ITEM", "ACHIEVEMENT", "STRATEGIC_IDEA", "MEETING_NOTE");
    private static final Set<String> SENTIMENTS = Set.of("POSITIVE", "NEGATIVE", "NEUTRAL");
    private static final Set<String> PRIORITIES = Set.of("NORMAL", "HIGH", "CRITICAL");
    private static final Set<String> HORIZONS = Set.of("THREE_TO_SIX_MONTHS", "ONE_YEAR", "ONE_TO_THREE_YEARS");
    private static final Set<String> IMPACT = Set.of("OPERATIONAL_EFFICIENCY", "COST_REDUCTION", "REVENUE_CONTRIBUTION",
            "CUSTOMER_EXPERIENCE", "STAKEHOLDER_SATISFACTION", "DELIVERY_SPEED", "RISK_REDUCTION", "REGULATORY_COMPLIANCE",
            "TECHNICAL_IMPROVEMENT", "INNOVATION", "ENGINEERING_PRODUCTIVITY", "TEAM_DEVELOPMENT", "STRATEGIC_TRANSFORMATION");
    private static final Set<String> CLARIFICATIONS = Set.of("AMBIGUOUS_EMPLOYEE", "UNKNOWN_EMPLOYEE", "EMPLOYEE_REQUIRED",
            "AMBIGUOUS_DATE", "TITLE_REQUIRED");
    private static final Pattern REF = Pattern.compile("\\[([OMFGAS]\\d{1,4})]");
    private static final Pattern REF_ID = Pattern.compile("[OMFGAS]\\d{1,4}");
    private static final int MAX_RECORDS = 25;

    private OutputValidator() {
    }

    public static List<Contracts.ProposedRecord> capture(JsonNode root, Contracts.CaptureRequest request) {
        JsonNode records = root.path("records");
        if (!records.isArray()) {
            throw AiServiceException.invalidOutput("Model output did not contain a records array");
        }
        Set<String> roster = new HashSet<>();
        request.teamOrEmpty().forEach(r -> roster.add(r.alias()));
        Set<String> compKeys = new HashSet<>();
        request.competenciesOrEmpty().forEach(c -> compKeys.add(c.key()));
        Set<String> catKeys = new HashSet<>();
        request.categoriesOrEmpty().forEach(c -> catKeys.add(c.key()));
        List<Contracts.ProposedRecord> out = new ArrayList<>();
        for (JsonNode r : records) {
            String type = text(r, "type");
            if (type == null || !TYPES.contains(type)) {
                continue;
            }
            String alias = text(r, "employeeAlias");
            List<String> clarifications = new ArrayList<>(filter(strings(r.path("clarifications")), CLARIFICATIONS));
            if (alias != null && !roster.contains(alias)) {
                alias = null;
            }
            LocalDate due = null;
            boolean ambiguous = r.path("dateAmbiguous").asBoolean(false);
            String dueText = text(r, "dueDateText");
            String dueRaw = text(r, "dueDate");
            if (dueRaw != null) {
                try {
                    due = LocalDate.parse(dueRaw);
                } catch (DateTimeParseException e) {
                    ambiguous = true;
                    dueText = dueText == null ? dueRaw : dueText;
                }
            }
            if (ambiguous) {
                due = null;
            }
            double confidence = r.path("confidence").isNumber() ? Math.max(0, Math.min(1, r.path("confidence").asDouble())) : 0.5;
            String sentiment = text(r, "sentiment");
            String priority = text(r, "priority");
            String horizon = text(r, "timeHorizon");
            String category = text(r, "agendaCategoryKey");
            out.add(new Contracts.ProposedRecord(type, limit(text(r, "sourceText"), 4000), limit(text(r, "title"), 200),
                    limit(text(r, "description"), 4000), alias, limit(text(r, "employeeMention"), 100),
                    sentiment != null && SENTIMENTS.contains(sentiment) ? sentiment : null,
                    filter(strings(r.path("competencyKeys")), compKeys), due, limit(dueText, 100), ambiguous,
                    priority != null && PRIORITIES.contains(priority) ? priority : "NORMAL",
                    limit(text(r, "projectReference"), 200), filter(strings(r.path("impactCategories")), IMPACT),
                    category != null && catKeys.contains(category) ? category : null,
                    horizon != null && HORIZONS.contains(horizon) ? horizon : null, confidence, clarifications));
            if (out.size() >= MAX_RECORDS) {
                break;
            }
        }
        return out;
    }

    public static Contracts.ReportResponse report(JsonNode root, Contracts.ReportRequest request) {
        List<ReportBlueprints.SectionSpec> specs = ReportBlueprints.sections(request.reportType(), request.variant(), request.context());
        Map<String, String> byKey = new HashMap<>();
        for (JsonNode s : root.path("sections")) {
            String key = text(s, "key");
            String content = text(s, "content");
            if (key != null && content != null && !content.isBlank()) {
                byKey.putIfAbsent(key, content.strip());
            }
        }
        Set<String> knownRefs = knownRefs(request.context());
        List<Contracts.Section> sections = new ArrayList<>();
        Set<String> cited = new LinkedHashSet<>();
        for (ReportBlueprints.SectionSpec spec : specs) {
            String content = byKey.get(spec.key());
            if (content == null) {
                throw AiServiceException.invalidOutput("Model output is missing a required section");
            }
            Matcher m = REF.matcher(content);
            while (m.find()) {
                if (!knownRefs.contains(m.group(1))) {
                    throw new AiServiceException(org.springframework.http.HttpStatus.BAD_GATEWAY, "ai-invalid-reference",
                            "Model output cited a source that was not provided");
                }
                cited.add(m.group(1));
            }
            sections.add(new Contracts.Section(spec.key(), spec.heading(request.lang()), limit(content, 20000)));
        }
        for (String ref : strings(root.path("references"))) {
            if (REF_ID.matcher(ref).matches() && knownRefs.contains(ref)) {
                cited.add(ref);
            }
        }
        String title = text(root, "title");
        return new Contracts.ReportResponse(title == null || title.isBlank()
                ? ReportBlueprints.title(request.reportType(), request.variant(), request.lang()) : limit(title, 200),
                sections, List.copyOf(cited), limitAll(strings(root.path("warnings"))),
                limitAll(strings(root.path("clarificationQuestions"))), null, null);
    }

    public static String refine(JsonNode root) {
        String text = text(root, "text");
        if (text == null || text.isBlank()) {
            throw AiServiceException.invalidOutput("Model output did not contain text");
        }
        return limit(text.strip(), 20000);
    }

    /** Collects every {@code ref} value in the context document. */
    public static Set<String> knownRefs(JsonNode node) {
        Set<String> refs = new HashSet<>();
        collect(node, refs);
        return refs;
    }

    private static void collect(JsonNode node, Set<String> refs) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            node.properties().forEach(e -> {
                if ("ref".equals(e.getKey()) && e.getValue().isTextual()) {
                    refs.add(e.getValue().asText());
                } else {
                    collect(e.getValue(), refs);
                }
            });
        } else if (node.isArray()) {
            node.forEach(n -> collect(n, refs));
        }
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.path(field);
        return v.isTextual() ? v.asText() : null;
    }

    private static List<String> strings(JsonNode arr) {
        List<String> out = new ArrayList<>();
        if (arr.isArray()) {
            arr.forEach(v -> {
                if (v.isTextual()) {
                    out.add(v.asText());
                }
            });
        }
        return out;
    }

    private static List<String> filter(List<String> values, Set<String> allowed) {
        return values.stream().filter(allowed::contains).distinct().toList();
    }

    private static List<String> limitAll(List<String> values) {
        return values.stream().limit(20).map(v -> limit(v, 500)).toList();
    }

    private static String limit(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
