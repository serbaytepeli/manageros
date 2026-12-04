package com.manageros.core.observation;

import com.manageros.core.observation.ObservationDtos.CompetencyCount;
import com.manageros.core.observation.ObservationDtos.CoverageResponse;
import com.manageros.core.observation.ObservationDtos.MonthCount;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure, deterministic observation-coverage analysis. These indicators describe how well a period is
 * documented; they intentionally say nothing about the employee's performance.
 */
public final class CoverageAnalyzer {

    public static final int MIN_OBSERVATIONS = 3;

    private CoverageAnalyzer() {
    }

    public static CoverageResponse analyze(UUID memberId, LocalDate start, LocalDate end, List<Observation> observations,
                                           Collection<UUID> applicableCompetencyIds) {
        Map<YearMonth, Integer> monthly = new LinkedHashMap<>();
        for (YearMonth m = YearMonth.from(start); !m.isAfter(YearMonth.from(end)); m = m.plusMonths(1)) {
            monthly.put(m, 0);
        }
        Map<Observation.Sentiment, Integer> sentiments = new EnumMap<>(Observation.Sentiment.class);
        for (Observation.Sentiment s : Observation.Sentiment.values()) {
            sentiments.put(s, 0);
        }
        Map<UUID, Integer> competencyCounts = new LinkedHashMap<>();
        LocalDate mostRecent = null;
        for (Observation o : observations) {
            monthly.merge(YearMonth.from(o.getObservedOn()), 1, Integer::sum);
            sentiments.merge(o.getSentiment(), 1, Integer::sum);
            o.getCompetencyIds().forEach(c -> competencyCounts.merge(c, 1, Integer::sum));
            if (mostRecent == null || o.getObservedOn().isAfter(mostRecent)) {
                mostRecent = o.getObservedOn();
            }
        }
        int total = observations.size();
        List<MonthCount> distribution = monthly.entrySet().stream()
                .map(e -> new MonthCount(e.getKey().toString(), e.getValue())).toList();
        List<String> limitedMonths = monthly.entrySet().stream()
                .filter(e -> e.getValue() == 0).map(e -> e.getKey().toString()).toList();
        List<UUID> uncovered = applicableCompetencyIds.stream().filter(id -> !competencyCounts.containsKey(id)).toList();
        List<CompetencyCount> coverage = competencyCounts.entrySet().stream()
                .sorted(Map.Entry.<UUID, Integer>comparingByValue(Comparator.reverseOrder()))
                .map(e -> new CompetencyCount(e.getKey(), e.getValue())).toList();

        boolean insufficient = total < MIN_OBSERVATIONS;
        boolean recencyBias = false;
        long periodDays = ChronoUnit.DAYS.between(start, end) + 1;
        if (total >= 4 && periodDays >= 60) {
            LocalDate recentCutoff = end.minusDays(periodDays / 4);
            long recent = observations.stream().filter(o -> o.getObservedOn().isAfter(recentCutoff)).count();
            recencyBias = recent * 2 > total;
        }
        boolean uneven = false;
        if (monthly.size() >= 3 && total > 0) {
            double mean = total / (double) monthly.size();
            double variance = monthly.values().stream().mapToDouble(v -> Math.pow(v - mean, 2)).sum() / monthly.size();
            double cv = Math.sqrt(variance) / mean;
            uneven = cv > 1.0 || limitedMonths.size() * 2 > monthly.size();
        }
        List<String> warnings = new ArrayList<>();
        if (insufficient) {
            warnings.add("INSUFFICIENT_DATA");
        }
        if (recencyBias) {
            warnings.add("POTENTIAL_RECENCY_BIAS");
        }
        if (uneven) {
            warnings.add("UNEVEN_COVERAGE");
        }
        if (!limitedMonths.isEmpty() && total > 0) {
            warnings.add("PERIODS_WITHOUT_OBSERVATIONS");
        }
        if (!uncovered.isEmpty() && total > 0) {
            warnings.add("UNCOVERED_COMPETENCIES");
        }
        return new CoverageResponse(memberId, start, end, total, distribution, sentiments, coverage, uncovered,
                mostRecent, limitedMonths, recencyBias, uneven, insufficient, warnings);
    }
}
