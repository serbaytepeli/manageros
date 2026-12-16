package com.manageros.ai.llm;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSON Schemas used for structured model output (strict: every property required, no extras). */
public final class OutputSchemas {

    private OutputSchemas() {
    }

    private static Map<String, Object> obj(Map<String, Object> props) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "object");
        m.put("properties", props);
        m.put("required", List.copyOf(props.keySet()));
        m.put("additionalProperties", false);
        return m;
    }

    private static Map<String, Object> str() {
        return Map.of("type", "string");
    }

    private static Map<String, Object> nullableStr() {
        return Map.of("type", List.of("string", "null"));
    }

    private static Map<String, Object> strArray() {
        return Map.of("type", "array", "items", str());
    }

    private static Map<String, Object> enumOf(List<String> values) {
        return Map.of("type", "string", "enum", values);
    }

    public static Map<String, Object> capture() {
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("type", enumOf(List.of("OBSERVATION", "FOLLOW_UP", "AGENDA_ITEM", "ACHIEVEMENT", "STRATEGIC_IDEA",
                "MEETING_NOTE", "COMPLETE_FOLLOW_UP", "RESCHEDULE_FOLLOW_UP")));
        rec.put("sourceText", str());
        rec.put("title", str());
        rec.put("description", nullableStr());
        rec.put("employeeAlias", nullableStr());
        rec.put("employeeMention", nullableStr());
        rec.put("sentiment", nullableStr());
        rec.put("competencyKeys", strArray());
        rec.put("dueDate", nullableStr());
        rec.put("dueDateText", nullableStr());
        rec.put("dateAmbiguous", Map.of("type", "boolean"));
        rec.put("priority", enumOf(List.of("NORMAL", "HIGH", "CRITICAL")));
        rec.put("projectReference", nullableStr());
        rec.put("impactCategories", strArray());
        rec.put("agendaCategoryKey", nullableStr());
        rec.put("timeHorizon", nullableStr());
        rec.put("confidence", Map.of("type", "number"));
        rec.put("clarifications", strArray());
        rec.put("reminderText", nullableStr());
        rec.put("reminderDate", nullableStr());
        rec.put("reminderTime", nullableStr());
        rec.put("targetFollowUpKey", nullableStr());
        rec.put("candidateFollowUpKeys", strArray());
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("records", Map.of("type", "array", "items", obj(rec)));
        return obj(root);
    }

    public static Map<String, Object> report() {
        Map<String, Object> section = new LinkedHashMap<>();
        section.put("key", str());
        section.put("content", str());
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("title", str());
        root.put("sections", Map.of("type", "array", "items", obj(section)));
        root.put("references", strArray());
        root.put("warnings", strArray());
        root.put("clarificationQuestions", strArray());
        return obj(root);
    }

    public static Map<String, Object> refine() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("text", str());
        return obj(root);
    }
}
