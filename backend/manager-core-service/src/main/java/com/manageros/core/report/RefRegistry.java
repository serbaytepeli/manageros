package com.manageros.core.report;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Short opaque references (O1, A2…) given to the AI instead of database identifiers. */
final class RefRegistry {

    record Target(ReportSourceReference.SourceType type, UUID id) {
    }

    private final Map<String, Target> refs = new LinkedHashMap<>();
    private final Map<ReportSourceReference.SourceType, Integer> counters = new LinkedHashMap<>();

    String register(ReportSourceReference.SourceType type, UUID id) {
        String prefix = switch (type) {
            case OBSERVATION -> "O";
            case MEETING_NOTE -> "M";
            case FOLLOW_UP -> "F";
            case AGENDA_ITEM -> "G";
            case ACHIEVEMENT -> "A";
            case STRATEGIC_IDEA -> "S";
        };
        int n = counters.merge(type, 1, Integer::sum);
        String ref = prefix + n;
        refs.put(ref, new Target(type, id));
        return ref;
    }

    Target resolve(String ref) {
        return refs.get(ref);
    }

    Map<String, Target> all() {
        return refs;
    }
}
