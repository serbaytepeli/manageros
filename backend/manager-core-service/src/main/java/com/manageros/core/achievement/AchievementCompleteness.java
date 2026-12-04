package com.manageros.core.achievement;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic check of which extended-STAR elements are missing. Used to prompt the manager for facts
 * instead of letting AI invent them.
 */
public final class AchievementCompleteness {

    private AchievementCompleteness() {
    }

    public static List<String> missing(Achievement a) {
        List<String> missing = new ArrayList<>();
        if (blank(a.getProblem())) missing.add("PROBLEM");
        if (blank(a.getActions())) missing.add("ACTIONS");
        if (blank(a.getResult())) missing.add("RESULT");
        if (blank(a.getManagerContribution())) missing.add("MANAGER_CONTRIBUTION");
        if (blank(a.getTeamContribution())) missing.add("TEAM_CONTRIBUTION");
        if (a.getMetrics().isEmpty()) missing.add("METRICS");
        if (a.getImpactCategories().isEmpty()) missing.add("IMPACT_CATEGORIES");
        if (blank(a.getEvidence())) missing.add("EVIDENCE");
        return missing;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
