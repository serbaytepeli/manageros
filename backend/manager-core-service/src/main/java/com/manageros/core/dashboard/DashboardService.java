package com.manageros.core.dashboard;

import com.manageros.core.achievement.AchievementDtos.AchievementResponse;
import com.manageros.core.achievement.AchievementService;
import com.manageros.core.agenda.AgendaService;
import com.manageros.core.followup.FollowUpDtos.FollowUpCounts;
import com.manageros.core.followup.FollowUpDtos.FollowUpResponse;
import com.manageros.core.followup.FollowUpDtos.View;
import com.manageros.core.followup.FollowUpService;
import com.manageros.core.observation.ObservationDtos.ObservationResponse;
import com.manageros.core.observation.ObservationService;
import com.manageros.core.report.ReportDtos.ReportSummary;
import com.manageros.core.report.ReportService;
import com.manageros.core.report.ReportType;
import com.manageros.core.strategy.StrategicIdea;
import com.manageros.core.strategy.StrategyDtos.StrategicIdeaResponse;
import com.manageros.core.strategy.StrategicIdeaService;
import com.manageros.core.team.TeamMember;
import com.manageros.core.team.TeamService;
import com.manageros.core.common.time.TimeService;
import com.manageros.core.user.PreferencesService;
import com.manageros.core.user.UserPreferences;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Dashboard and daily briefing are computed with deterministic code only — no LLM involvement. */
@Service
public class DashboardService {

    public static final int LIMITED_COVERAGE_DAYS = 45;

    public record WeeklyReportReminder(boolean due, LocalDate weekStart, LocalDate weekEnd, Instant lastWeeklyReportAt) {
    }

    public record MemberCoverage(UUID teamMemberId, String name, LocalDate lastObservation, Long daysSince) {
    }

    public record DashboardResponse(LocalDate today, String timeZone, long activeTeamMembers, FollowUpCounts followUpCounts,
                                    List<FollowUpResponse> todayFollowUps, List<FollowUpResponse> overdueFollowUps,
                                    List<FollowUpResponse> criticalFollowUps, List<FollowUpResponse> pendingResponses,
                                    List<ObservationResponse> recentObservations, long weeklyAgendaItems,
                                    List<AchievementResponse> recentAchievements, long activeStrategicIdeas,
                                    List<StrategicIdeaResponse> strategicIdeas, List<ReportSummary> recentReports,
                                    WeeklyReportReminder weeklyReportReminder) {
    }

    public record BriefingResponse(LocalDate date, List<FollowUpResponse> today, List<FollowUpResponse> overdue,
                                   List<FollowUpResponse> critical, List<FollowUpResponse> pendingResponses,
                                   List<FollowUpResponse> upcomingDeadlines, WeeklyReportReminder weeklyReportReminder,
                                   List<MemberCoverage> limitedObservationCoverage) {
    }

    private final TeamService team;
    private final FollowUpService followUps;
    private final ObservationService observations;
    private final AgendaService agenda;
    private final AchievementService achievements;
    private final StrategicIdeaService ideas;
    private final ReportService reports;
    private final PreferencesService preferences;
    private final TimeService time;

    public DashboardService(TeamService team, FollowUpService followUps, ObservationService observations,
                            AgendaService agenda, AchievementService achievements, StrategicIdeaService ideas,
                            ReportService reports, PreferencesService preferences, TimeService time) {
        this.team = team;
        this.followUps = followUps;
        this.observations = observations;
        this.agenda = agenda;
        this.achievements = achievements;
        this.ideas = ideas;
        this.reports = reports;
        this.preferences = preferences;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public DashboardResponse dashboard(UUID ownerId) {
        UserPreferences prefs = preferences.getEntity(ownerId);
        ZoneId zone = TimeService.zoneOrDefault(prefs.getTimeZone());
        LocalDate today = time.today(zone);
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<StrategicIdeaResponse> activeIdeas = ideas.list(ownerId, null, null, false).stream()
                .filter(i -> i.status() != StrategicIdea.Status.IMPLEMENTED).toList();
        return new DashboardResponse(today, zone.getId(), team.activeCount(ownerId), followUps.counts(ownerId),
                view(ownerId, View.TODAY, 5), view(ownerId, View.OVERDUE, 5), view(ownerId, View.CRITICAL, 5),
                view(ownerId, View.WAITING, 5), observations.recent(ownerId, 5),
                agenda.countBetween(ownerId, weekStart, weekStart.plusDays(6)), achievements.recent(ownerId, 3),
                activeIdeas.size(), activeIdeas.stream().limit(3).toList(), reports.recent(ownerId, 3),
                weeklyReminder(ownerId, prefs, today, weekStart));
    }

    @Transactional(readOnly = true)
    public BriefingResponse briefing(UUID ownerId) {
        UserPreferences prefs = preferences.getEntity(ownerId);
        ZoneId zone = TimeService.zoneOrDefault(prefs.getTimeZone());
        LocalDate today = time.today(zone);
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<FollowUpResponse> upcoming = view(ownerId, View.UPCOMING, 100).stream()
                .filter(f -> f.dueDate() != null && !f.dueDate().isAfter(today.plusDays(7))).limit(10).toList();
        Map<UUID, LocalDate> last = observations.lastObservationDates(ownerId);
        List<MemberCoverage> limited = team.active(ownerId).stream()
                .map(m -> coverage(m, last.get(m.getId()), today))
                .filter(c -> c.lastObservation() == null || c.daysSince() >= LIMITED_COVERAGE_DAYS)
                .sorted(Comparator.comparing(MemberCoverage::daysSince, Comparator.nullsFirst(Comparator.reverseOrder())))
                .toList();
        return new BriefingResponse(today, view(ownerId, View.TODAY, 20), view(ownerId, View.OVERDUE, 20),
                view(ownerId, View.CRITICAL, 20), view(ownerId, View.WAITING, 20), upcoming,
                weeklyReminder(ownerId, prefs, today, weekStart), limited);
    }

    private static MemberCoverage coverage(TeamMember m, LocalDate last, LocalDate today) {
        return new MemberCoverage(m.getId(), m.preferredName(), last, last == null ? null : ChronoUnit.DAYS.between(last, today));
    }

    private List<FollowUpResponse> view(UUID ownerId, View view, int limit) {
        return followUps.search(ownerId, new FollowUpService.Filter(view, null, null, null), 0, limit).items();
    }

    private WeeklyReportReminder weeklyReminder(UUID ownerId, UserPreferences prefs, LocalDate today, LocalDate weekStart) {
        List<ReportSummary> weekly = reports.list(ownerId, ReportType.WEEKLY_EXECUTIVE, null, null, null, null, true);
        Instant last = weekly.isEmpty() ? null : weekly.get(0).createdAt();
        ZoneId zone = TimeService.zoneOrDefault(prefs.getTimeZone());
        boolean thisWeek = last != null && !last.atZone(zone).toLocalDate().isBefore(weekStart);
        boolean due = prefs.isWeeklyReminderEnabled() && !thisWeek
                && today.getDayOfWeek().getValue() >= prefs.getWeeklyReminderDay();
        return new WeeklyReportReminder(due, weekStart, weekStart.plusDays(6), last);
    }
}
