package com.manageros.core.report;

import java.util.EnumSet;
import java.util.Set;

public enum ReportType {
    ONE_TO_ONE_PREP, ANNUAL_REVIEW, MID_YEAR_REVIEW, DEVELOPMENT_CONVERSATION, CRITICAL_FEEDBACK, OBSERVATION_SUMMARY,
    WEEKLY_EXECUTIVE, ACHIEVEMENT_NARRATIVE, SELF_PERFORMANCE, STRATEGY_ANALYSIS;

    public static final Set<ReportType> EMPLOYEE_TYPES = EnumSet.of(ONE_TO_ONE_PREP, ANNUAL_REVIEW, MID_YEAR_REVIEW,
            DEVELOPMENT_CONVERSATION, CRITICAL_FEEDBACK, OBSERVATION_SUMMARY);

    public boolean isEmployeeReport() {
        return EMPLOYEE_TYPES.contains(this);
    }
}
