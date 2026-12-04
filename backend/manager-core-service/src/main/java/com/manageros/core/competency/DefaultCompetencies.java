package com.manageros.core.competency;

import com.manageros.core.team.TeamMember.Role;
import java.util.ArrayList;
import java.util.List;

/** Built-in competency catalogue (codes are localised by the mobile client). */
public final class DefaultCompetencies {

    public record Definition(String code, Role role) {
    }

    public static final List<String> COMMON = List.of("PROACTIVITY", "COMMUNICATION", "OWNERSHIP", "ACCOUNTABILITY",
            "TEAMWORK", "PROBLEM_SOLVING", "TIME_MANAGEMENT", "LEADERSHIP", "LEARNING_AND_DEVELOPMENT",
            "DELIVERY_QUALITY", "STAKEHOLDER_MANAGEMENT");

    public static final List<String> DEVELOPER = List.of("TECHNICAL_COMPETENCY", "CODE_QUALITY",
            "SOFTWARE_ARCHITECTURE", "CODE_REVIEW", "TESTING", "SECURITY_AWARENESS", "TECHNICAL_DEBT_MANAGEMENT",
            "TECHNICAL_MENTORING", "ENGINEERING_PRODUCTIVITY", "INNOVATION");

    public static final List<String> ANALYST = List.of("ANALYSIS_QUALITY", "BUSINESS_KNOWLEDGE",
            "REQUIREMENTS_MANAGEMENT", "DOCUMENTATION", "IMPACT_ANALYSIS", "TEST_SCENARIO_QUALITY",
            "STAKEHOLDER_COMMUNICATION", "PROCESS_IMPROVEMENT", "REQUIREMENT_TRACEABILITY", "BUSINESS_VALUE_AWARENESS");

    private DefaultCompetencies() {
    }

    public static List<Definition> all() {
        List<Definition> result = new ArrayList<>();
        COMMON.forEach(c -> result.add(new Definition(c, null)));
        DEVELOPER.forEach(c -> result.add(new Definition(c, Role.SOFTWARE_DEVELOPER)));
        ANALYST.forEach(c -> result.add(new Definition(c, Role.BUSINESS_ANALYST)));
        return result;
    }
}
