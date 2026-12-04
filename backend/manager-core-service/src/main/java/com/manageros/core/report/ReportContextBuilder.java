package com.manageros.core.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.manageros.core.achievement.Achievement;
import com.manageros.core.achievement.AchievementCompleteness;
import com.manageros.core.achievement.AchievementService;
import com.manageros.core.agenda.AgendaCategory;
import com.manageros.core.agenda.AgendaItem;
import com.manageros.core.agenda.AgendaService;
import com.manageros.core.ai.Pseudonymizer;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.i18n.Labels;
import com.manageros.core.competency.Competency;
import com.manageros.core.competency.CompetencyService;
import com.manageros.core.followup.FollowUp;
import com.manageros.core.followup.FollowUpHistory;
import com.manageros.core.followup.FollowUpService;
import com.manageros.core.meeting.MeetingNote;
import com.manageros.core.meeting.MeetingNoteService;
import com.manageros.core.observation.CoverageAnalyzer;
import com.manageros.core.observation.Observation;
import com.manageros.core.observation.ObservationDtos.CoverageResponse;
import com.manageros.core.observation.ObservationService;
import com.manageros.core.report.ReportDtos.GenerateReportRequest;
import com.manageros.core.report.ReportSourceReference.SourceType;
import com.manageros.core.strategy.StrategicIdea;
import com.manageros.core.strategy.StrategicIdeaService;
import com.manageros.core.team.TeamMember;
import com.manageros.core.team.TeamService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assembles the minimal, authorised, pseudonymised data set for each report type. Every record is loaded
 * through owner-scoped services, so data from other managers can never enter an AI request.
 */
@Component
public class ReportContextBuilder {

    record BuiltContext(ObjectNode context, RefRegistry refs, Pseudonymizer pseudonymizer, LocalDate periodStart,
                        LocalDate periodEnd, TeamMember subject, List<String> deterministicWarnings) {
    }

    private final ObjectMapper mapper;
    private final TeamService team;
    private final ObservationService observations;
    private final CompetencyService competencies;
    private final MeetingNoteService meetings;
    private final FollowUpService followUps;
    private final AgendaService agenda;
    private final AchievementService achievements;
    private final StrategicIdeaService ideas;

    public ReportContextBuilder(ObjectMapper mapper, TeamService team, ObservationService observations,
                                CompetencyService competencies, MeetingNoteService meetings, FollowUpService followUps,
                                AgendaService agenda, AchievementService achievements, StrategicIdeaService ideas) {
        this.mapper = mapper;
        this.team = team;
        this.observations = observations;
        this.competencies = competencies;
        this.meetings = meetings;
        this.followUps = followUps;
        this.agenda = agenda;
        this.achievements = achievements;
        this.ideas = ideas;
    }

    @Transactional(readOnly = true)
    public BuiltContext build(UUID ownerId, GenerateReportRequest r, String language, LocalDate today, ZoneId zone) {
        Pseudonymizer pseudo = new Pseudonymizer(team.all(ownerId));
        RefRegistry refs = new RefRegistry();
        if (r.reportType().isEmployeeReport()) {
            return employee(ownerId, r, language, today, pseudo, refs);
        }
        return switch (r.reportType()) {
            case WEEKLY_EXECUTIVE -> weekly(ownerId, r, language, today, zone, pseudo, refs);
            case ACHIEVEMENT_NARRATIVE -> achievementNarrative(ownerId, r, language, pseudo, refs);
            case SELF_PERFORMANCE -> selfPerformance(ownerId, r, language, today, pseudo, refs);
            case STRATEGY_ANALYSIS -> strategy(ownerId, r, language, pseudo, refs);
            default -> throw new BadRequestException("unsupported-report-type", "Unsupported report type");
        };
    }

    private BuiltContext employee(UUID ownerId, GenerateReportRequest r, String lang, LocalDate today,
                                  Pseudonymizer pseudo, RefRegistry refs) {
        if (r.teamMemberId() == null) {
            throw new BadRequestException("team-member-required", "Employee reports require a team member");
        }
        TeamMember member = team.require(ownerId, r.teamMemberId());
        LocalDate end = r.periodEnd() != null ? r.periodEnd() : today;
        LocalDate start = r.periodStart() != null ? r.periodStart() : end.minusMonths(defaultMonths(r)).plusDays(1);
        validatePeriod(start, end);
        List<Observation> obs = observations.forReport(ownerId, member.getId(), start, end);
        if (r.observationIds() != null && !r.observationIds().isEmpty()) {
            Set<UUID> selected = new HashSet<>(r.observationIds());
            obs = obs.stream().filter(o -> selected.contains(o.getId())).toList();
            if (obs.size() != selected.size()) {
                throw new BadRequestException("invalid-observation-selection",
                        "Selected observations must belong to the team member and the reporting period");
            }
        }
        List<Competency> comps = competencies.entities(ownerId);
        Map<UUID, Competency> compById = comps.stream().collect(Collectors.toMap(Competency::getId, Function.identity()));

        ObjectNode ctx = mapper.createObjectNode();
        ObjectNode subject = ctx.putObject("subject");
        subject.put("alias", pseudo.aliasOf(member.getId()));
        subject.put("role", member.getRole().name());
        subject.put("seniority", member.getSeniority().name());
        if (member.getCustomTitle() != null) {
            subject.put("title", member.getCustomTitle());
        }
        ArrayNode obsArray = ctx.putArray("observations");
        for (Observation o : obs.stream().sorted((a, b) -> a.getObservedOn().compareTo(b.getObservedOn())).toList()) {
            ObjectNode n = obsArray.addObject();
            n.put("ref", refs.register(SourceType.OBSERVATION, o.getId()));
            n.put("date", o.getObservedOn().toString());
            n.put("sentiment", o.getSentiment().name());
            n.put("title", pseudo.pseudonymize(o.getTitle()));
            n.put("text", pseudo.pseudonymize(o.getRefinedText() != null ? o.getRefinedText() : o.getOriginalText()));
            ArrayNode c = n.putArray("competencies");
            o.getCompetencyIds().stream().map(compById::get).filter(java.util.Objects::nonNull)
                    .forEach(comp -> c.add(label(comp, lang)));
            putIf(n, "context", pseudo.pseudonymize(o.getContext()));
            putIf(n, "businessImpact", pseudo.pseudonymize(o.getBusinessImpact()));
            putIf(n, "project", o.getProjectReference());
        }
        ArrayNode notes = ctx.putArray("meetingNotes");
        for (MeetingNote m : meetings.entities(ownerId, member.getId(), start, end)) {
            ObjectNode n = notes.addObject();
            n.put("ref", refs.register(SourceType.MEETING_NOTE, m.getId()));
            n.put("date", m.getMeetingDate().toString());
            n.put("title", pseudo.pseudonymize(m.getTitle()));
            putIf(n, "notes", pseudo.pseudonymize(m.getNotes()));
            putIf(n, "employeeFeedback", pseudo.pseudonymize(m.getEmployeeFeedback()));
            putIf(n, "managerCommitments", pseudo.pseudonymize(m.getManagerCommitments()));
            putIf(n, "agreedActions", pseudo.pseudonymize(m.getAgreedActions()));
        }
        ArrayNode fus = ctx.putArray("openFollowUps");
        followUps.openFollowUps(ownerId).stream().filter(f -> member.getId().equals(f.teamMemberId())).forEach(f -> {
            ObjectNode n = fus.addObject();
            n.put("ref", refs.register(SourceType.FOLLOW_UP, f.id()));
            n.put("title", pseudo.pseudonymize(f.title()));
            n.put("status", f.status().name());
            n.put("priority", f.priority().name());
            if (f.dueDate() != null) {
                n.put("dueDate", f.dueDate().toString());
            }
        });
        List<UUID> applicable = comps.stream().filter(c -> !c.isArchived() && c.appliesTo(member.getRole()))
                .map(Competency::getId).toList();
        CoverageResponse coverage = CoverageAnalyzer.analyze(member.getId(), start, end, obs, applicable);
        ObjectNode cov = ctx.putObject("coverage");
        cov.put("totalObservations", coverage.totalObservations());
        cov.set("sentimentDistribution", mapper.valueToTree(coverage.sentimentDistribution()));
        cov.set("monthlyDistribution", mapper.valueToTree(coverage.monthlyDistribution()));
        cov.put("mostRecentObservation", coverage.mostRecentObservation() == null ? null : coverage.mostRecentObservation().toString());
        cov.set("warnings", mapper.valueToTree(coverage.warnings()));
        ArrayNode uncovered = cov.putArray("uncoveredCompetencies");
        coverage.uncoveredCompetencyIds().stream().map(compById::get).forEach(c -> uncovered.add(label(c, lang)));
        ArrayNode catalog = ctx.putArray("competencyCatalog");
        applicable.stream().map(compById::get).forEach(c -> catalog.add(label(c, lang)));
        return new BuiltContext(ctx, refs, pseudo, start, end, member, coverage.warnings());
    }

    private BuiltContext weekly(UUID ownerId, GenerateReportRequest r, String lang, LocalDate today, ZoneId zone,
                                Pseudonymizer pseudo, RefRegistry refs) {
        LocalDate end = r.periodEnd() != null ? r.periodEnd() : today;
        LocalDate start = r.periodStart() != null ? r.periodStart() : end.minusDays(6);
        validatePeriod(start, end);
        ObjectNode ctx = mapper.createObjectNode();
        List<AgendaCategory> cats = agenda.categoryEntities(ownerId).stream().filter(AgendaCategory::isEnabled).toList();
        List<AgendaItem> items = agenda.itemsBetween(ownerId, start, end).stream().filter(AgendaItem::isIncludeInReport).toList();
        ArrayNode categories = ctx.putArray("categories");
        int ci = 0;
        for (AgendaCategory c : cats) {
            ObjectNode cn = categories.addObject();
            cn.put("key", "C" + (++ci));
            cn.put("label", c.getName() != null ? c.getName() : Labels.of(c.getCode(), lang));
            ArrayNode arr = cn.putArray("items");
            items.stream().filter(i -> i.getCategoryId().equals(c.getId())).forEach(i -> {
                ObjectNode n = arr.addObject();
                n.put("ref", refs.register(SourceType.AGENDA_ITEM, i.getId()));
                n.put("title", pseudo.pseudonymize(i.getTitle()));
                putIf(n, "description", pseudo.pseudonymize(i.getDescription()));
                n.put("status", i.getStatus().name());
                n.put("priority", i.getPriority().name());
                n.put("date", i.getRelevantDate().toString());
                putIf(n, "project", i.getProjectReference());
                putIf(n, "businessImpact", pseudo.pseudonymize(i.getBusinessImpact()));
                putIf(n, "nextAction", pseudo.pseudonymize(i.getNextAction()));
                if (i.getTargetDate() != null) {
                    n.put("targetDate", i.getTargetDate().toString());
                }
                n.put("carriedForward", i.getCarriedFromId() != null);
                n.put("noRecentUpdate", i.getUpdatedAt() != null && !i.isResolved()
                        && ChronoUnit.DAYS.between(i.getUpdatedAt().atZone(zone).toLocalDate(), today) >= 14);
            });
        }
        if (r.followUpIds() != null && !r.followUpIds().isEmpty()) {
            ArrayNode arr = ctx.putArray("followUpUpdates");
            Map<UUID, List<FollowUpHistory>> history = followUps.historyBetween(ownerId,
                    start.atStartOfDay(zone).toInstant(), end.plusDays(1).atStartOfDay(zone).toInstant()).stream()
                    .collect(Collectors.groupingBy(FollowUpHistory::getFollowUpId));
            for (var f : followUps.byIds(ownerId, r.followUpIds())) {
                ObjectNode n = arr.addObject();
                n.put("ref", refs.register(SourceType.FOLLOW_UP, f.id()));
                n.put("title", pseudo.pseudonymize(f.title()));
                n.put("status", f.status().name());
                n.put("priority", f.priority().name());
                if (f.dueDate() != null) {
                    n.put("dueDate", f.dueDate().toString());
                }
                ArrayNode updates = n.putArray("updatesInPeriod");
                history.getOrDefault(f.id(), List.of()).forEach(h -> {
                    ObjectNode u = updates.addObject();
                    u.put("type", h.getEventType().name());
                    if (h.getToStatus() != null) {
                        u.put("status", h.getToStatus().name());
                    }
                    putIf(u, "note", pseudo.pseudonymize(h.getNote()));
                });
            }
        }
        addAchievements(ctx, ownerId, r.achievementIds(), lang, pseudo, refs);
        addIdeas(ctx, ownerId, r.strategicIdeaIds(), pseudo, refs);
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        LocalDate prevEnd = start.minusDays(1);
        LocalDate prevStart = prevEnd.minusDays(days - 1);
        List<AgendaItem> previous = agenda.itemsBetween(ownerId, prevStart, prevEnd);
        ObjectNode prev = ctx.putObject("previousPeriod");
        prev.put("start", prevStart.toString());
        prev.put("end", prevEnd.toString());
        prev.put("itemCount", previous.size());
        prev.put("resolvedCount", previous.stream().filter(AgendaItem::isResolved).count());
        Set<UUID> carriedNow = items.stream().map(AgendaItem::getCarriedFromId).filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        prev.put("carriedForwardCount", previous.stream().filter(p -> carriedNow.contains(p.getId())).count());
        ctx.put("currentItemCount", items.size());
        List<String> warnings = items.isEmpty() ? List.of("NO_AGENDA_ITEMS") : List.of();
        return new BuiltContext(ctx, refs, pseudo, start, end, null, warnings);
    }

    private BuiltContext achievementNarrative(UUID ownerId, GenerateReportRequest r, String lang, Pseudonymizer pseudo,
                                              RefRegistry refs) {
        if (r.achievementId() == null) {
            throw new BadRequestException("achievement-required", "Achievement narratives require an achievement");
        }
        Achievement a = achievements.require(ownerId, r.achievementId());
        ObjectNode ctx = mapper.createObjectNode();
        ctx.set("achievement", achievementNode(a, lang, pseudo, refs));
        ctx.set("missingInformation", mapper.valueToTree(AchievementCompleteness.missing(a)));
        return new BuiltContext(ctx, refs, pseudo, a.getAchievedOn(), a.getAchievedOn(), null,
                AchievementCompleteness.missing(a).isEmpty() ? List.of() : List.of("ACHIEVEMENT_INFORMATION_INCOMPLETE"));
    }

    private BuiltContext selfPerformance(UUID ownerId, GenerateReportRequest r, String lang, LocalDate today,
                                         Pseudonymizer pseudo, RefRegistry refs) {
        LocalDate end = r.periodEnd() != null ? r.periodEnd() : today;
        LocalDate start = r.periodStart() != null ? r.periodStart() : end.minusYears(1).plusDays(1);
        validatePeriod(start, end);
        ObjectNode ctx = mapper.createObjectNode();
        List<UUID> achievementIds = r.achievementIds() != null && !r.achievementIds().isEmpty() ? r.achievementIds()
                : achievements.between(ownerId, start, end).stream().map(Achievement::getId).toList();
        addAchievements(ctx, ownerId, achievementIds, lang, pseudo, refs);
        addIdeas(ctx, ownerId, r.strategicIdeaIds(), pseudo, refs);
        List<String> warnings = achievementIds.isEmpty() ? List.of("NO_ACHIEVEMENTS_IN_PERIOD") : List.of();
        return new BuiltContext(ctx, refs, pseudo, start, end, null, warnings);
    }

    private BuiltContext strategy(UUID ownerId, GenerateReportRequest r, String lang, Pseudonymizer pseudo, RefRegistry refs) {
        if (r.strategicIdeaId() == null) {
            throw new BadRequestException("strategic-idea-required", "Strategy analysis requires a strategic idea");
        }
        StrategicIdea idea = ideas.byIds(ownerId, List.of(r.strategicIdeaId())).get(0);
        if (idea.getStatus() == StrategicIdea.Status.ARCHIVED) {
            throw new ConflictException("idea-archived", "Archived ideas cannot be analysed");
        }
        ObjectNode ctx = mapper.createObjectNode();
        ctx.set("idea", ideaNode(idea, pseudo, refs));
        ctx.put("timeHorizon", (r.timeHorizon() != null ? r.timeHorizon() : idea.getTimeHorizon()).name());
        ctx.put("targetAudience", (r.targetAudience() != null ? r.targetAudience() : idea.getTargetAudience()).name());
        ArrayNode linked = ctx.putArray("linkedAchievements");
        if (!idea.getAchievementIds().isEmpty()) {
            achievements.byIds(ownerId, idea.getAchievementIds()).forEach(a -> linked.add(achievementNode(a, lang, pseudo, refs)));
        }
        return new BuiltContext(ctx, refs, pseudo, null, null, null, List.of());
    }

    private void addAchievements(ObjectNode ctx, UUID ownerId, Collection<UUID> ids, String lang, Pseudonymizer pseudo,
                                 RefRegistry refs) {
        ArrayNode arr = ctx.putArray("achievements");
        if (ids != null && !ids.isEmpty()) {
            achievements.byIds(ownerId, ids).stream()
                    .sorted((a, b) -> a.getAchievedOn().compareTo(b.getAchievedOn()))
                    .forEach(a -> arr.add(achievementNode(a, lang, pseudo, refs)));
        }
    }

    private void addIdeas(ObjectNode ctx, UUID ownerId, Collection<UUID> ids, Pseudonymizer pseudo, RefRegistry refs) {
        ArrayNode arr = ctx.putArray("strategicIdeas");
        if (ids != null && !ids.isEmpty()) {
            ideas.byIds(ownerId, ids).forEach(i -> arr.add(ideaNode(i, pseudo, refs)));
        }
    }

    private ObjectNode achievementNode(Achievement a, String lang, Pseudonymizer pseudo, RefRegistry refs) {
        ObjectNode n = mapper.createObjectNode();
        n.put("ref", refs.register(SourceType.ACHIEVEMENT, a.getId()));
        n.put("title", pseudo.pseudonymize(a.getTitle()));
        n.put("description", pseudo.pseudonymize(a.getDescription()));
        n.put("date", a.getAchievedOn().toString());
        putIf(n, "project", a.getProjectReference());
        putIf(n, "problem", pseudo.pseudonymize(a.getProblem()));
        putIf(n, "challenges", pseudo.pseudonymize(a.getChallenges()));
        putIf(n, "actions", pseudo.pseudonymize(a.getActions()));
        putIf(n, "teamContribution", pseudo.pseudonymize(a.getTeamContribution()));
        putIf(n, "managerContribution", pseudo.pseudonymize(a.getManagerContribution()));
        putIf(n, "result", pseudo.pseudonymize(a.getResult()));
        putIf(n, "evidence", pseudo.pseudonymize(a.getEvidence()));
        ArrayNode impact = n.putArray("impactCategories");
        a.getImpactCategories().forEach(c -> impact.add(Labels.of(c.name(), lang)));
        ArrayNode metrics = n.putArray("metrics");
        a.getMetrics().forEach(m -> {
            ObjectNode mn = metrics.addObject();
            mn.put("name", m.getName());
            mn.put("value", m.getValue());
            putIf(mn, "unit", m.getUnit());
        });
        ArrayNode members = n.putArray("teamMembers");
        a.getTeamMemberIds().forEach(id -> {
            String alias = pseudo.aliasOf(id);
            if (alias != null) {
                members.add(alias);
            }
        });
        return n;
    }

    private ObjectNode ideaNode(StrategicIdea i, Pseudonymizer pseudo, RefRegistry refs) {
        ObjectNode n = mapper.createObjectNode();
        n.put("ref", refs.register(SourceType.STRATEGIC_IDEA, i.getId()));
        n.put("title", pseudo.pseudonymize(i.getTitle()));
        n.put("description", pseudo.pseudonymize(i.getDescription()));
        putIf(n, "currentProblem", pseudo.pseudonymize(i.getCurrentProblem()));
        putIf(n, "currentState", pseudo.pseudonymize(i.getCurrentState()));
        putIf(n, "desiredState", pseudo.pseudonymize(i.getDesiredState()));
        putIf(n, "strategicObjective", pseudo.pseudonymize(i.getStrategicObjective()));
        putIf(n, "expectedBenefits", pseudo.pseudonymize(i.getExpectedBenefits()));
        putIf(n, "dependencies", pseudo.pseudonymize(i.getDependencies()));
        putIf(n, "risks", pseudo.pseudonymize(i.getRisks()));
        putIf(n, "project", i.getProjectReference());
        n.put("status", i.getStatus().name());
        n.put("timeHorizon", i.getTimeHorizon().name());
        n.set("tags", mapper.valueToTree(i.getTags()));
        return n;
    }

    private static int defaultMonths(GenerateReportRequest r) {
        return switch (r.reportType()) {
            case ANNUAL_REVIEW -> 12;
            case MID_YEAR_REVIEW -> 6;
            case ONE_TO_ONE_PREP, CRITICAL_FEEDBACK -> 3;
            default -> 6;
        };
    }

    private static void validatePeriod(LocalDate start, LocalDate end) {
        if (start.isAfter(end)) {
            throw new BadRequestException("invalid-date-range", "Start date must not be after end date");
        }
        if (ChronoUnit.DAYS.between(start, end) > 800) {
            throw new BadRequestException("period-too-long", "Reporting period must not exceed two years");
        }
    }

    static String label(Competency c, String lang) {
        return c.getName() != null ? c.getName() : Labels.of(c.getCode(), lang);
    }

    private static void putIf(ObjectNode n, String field, String value) {
        if (value != null && !value.isBlank()) {
            n.put(field, value);
        }
    }
}
