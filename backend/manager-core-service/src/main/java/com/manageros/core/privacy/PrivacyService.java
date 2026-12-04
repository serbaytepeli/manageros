package com.manageros.core.privacy;

import com.manageros.core.achievement.Achievement;
import com.manageros.core.achievement.AchievementRepository;
import com.manageros.core.achievement.AchievementService;
import com.manageros.core.agenda.AgendaItem;
import com.manageros.core.agenda.AgendaItemRepository;
import com.manageros.core.agenda.AgendaService;
import com.manageros.core.auth.AuthService;
import com.manageros.core.auth.UserRepository;
import com.manageros.core.capture.CaptureDraft;
import com.manageros.core.capture.CaptureDraftRepository;
import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.time.TimeService;
import com.manageros.core.competency.CompetencyService;
import com.manageros.core.followup.FollowUp;
import com.manageros.core.followup.FollowUpRepository;
import com.manageros.core.followup.FollowUpService;
import com.manageros.core.meeting.MeetingNote;
import com.manageros.core.meeting.MeetingNoteRepository;
import com.manageros.core.meeting.MeetingNoteService;
import com.manageros.core.observation.Observation;
import com.manageros.core.observation.ObservationRepository;
import com.manageros.core.observation.ObservationService;
import com.manageros.core.report.Report;
import com.manageros.core.report.ReportRepository;
import com.manageros.core.report.ReportService;
import com.manageros.core.report.ReportSourceReferenceRepository;
import com.manageros.core.report.ReportVersion;
import com.manageros.core.report.ReportVersionRepository;
import com.manageros.core.strategy.StrategicIdea;
import com.manageros.core.strategy.StrategicIdeaRepository;
import com.manageros.core.strategy.StrategicIdeaService;
import com.manageros.core.team.TeamMember;
import com.manageros.core.team.TeamMemberRepository;
import com.manageros.core.team.TeamService;
import com.manageros.core.user.PreferencesService;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Data export, permanent deletion of team members (with redaction of their names from related free text),
 * erasure of all content and account deletion.
 */
@Service
public class PrivacyService {

    private final EntityManager em;
    private final TeamMemberRepository members;
    private final ObservationRepository observations;
    private final FollowUpRepository followUps;
    private final MeetingNoteRepository meetingNotes;
    private final ReportRepository reports;
    private final ReportVersionRepository reportVersions;
    private final ReportSourceReferenceRepository reportRefs;
    private final AchievementRepository achievements;
    private final AgendaItemRepository agendaItems;
    private final StrategicIdeaRepository ideas;
    private final CaptureDraftRepository drafts;
    private final UserRepository users;
    private final AuthService auth;
    private final AuditService audit;
    private final TimeService time;
    // services used for export
    private final TeamService teamService;
    private final ObservationService observationService;
    private final FollowUpService followUpService;
    private final MeetingNoteService meetingService;
    private final AchievementService achievementService;
    private final StrategicIdeaService ideaService;
    private final AgendaService agendaService;
    private final CompetencyService competencyService;
    private final ReportService reportService;
    private final PreferencesService preferences;

    public PrivacyService(EntityManager em, TeamMemberRepository members, ObservationRepository observations,
                          FollowUpRepository followUps, MeetingNoteRepository meetingNotes, ReportRepository reports,
                          ReportVersionRepository reportVersions, ReportSourceReferenceRepository reportRefs,
                          AchievementRepository achievements, AgendaItemRepository agendaItems,
                          StrategicIdeaRepository ideas, CaptureDraftRepository drafts, UserRepository users,
                          AuthService auth, AuditService audit, TimeService time, TeamService teamService,
                          ObservationService observationService, FollowUpService followUpService,
                          MeetingNoteService meetingService, AchievementService achievementService,
                          StrategicIdeaService ideaService, AgendaService agendaService,
                          CompetencyService competencyService, ReportService reportService,
                          PreferencesService preferences) {
        this.em = em;
        this.members = members;
        this.observations = observations;
        this.followUps = followUps;
        this.meetingNotes = meetingNotes;
        this.reports = reports;
        this.reportVersions = reportVersions;
        this.reportRefs = reportRefs;
        this.achievements = achievements;
        this.agendaItems = agendaItems;
        this.ideas = ideas;
        this.drafts = drafts;
        this.users = users;
        this.auth = auth;
        this.audit = audit;
        this.time = time;
        this.teamService = teamService;
        this.observationService = observationService;
        this.followUpService = followUpService;
        this.meetingService = meetingService;
        this.achievementService = achievementService;
        this.ideaService = ideaService;
        this.agendaService = agendaService;
        this.competencyService = competencyService;
        this.reportService = reportService;
        this.preferences = preferences;
    }

    // ------------------------------------------------------------------ export

    @Transactional(readOnly = true)
    public Map<String, Object> export(UUID ownerId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("exportedAt", time.now());
        data.put("format", "manageros-export-v1");
        data.put("user", auth.me(ownerId));
        data.put("preferences", preferences.get(ownerId));
        data.put("teamMembers", teamService.all(ownerId).stream().map(m -> teamService.get(ownerId, m.getId())).toList());
        data.put("competencies", competencyService.list(ownerId, true, null));
        data.put("observations", observationService.search(ownerId,
                new ObservationService.Filter(null, null, null, null, null, null, null, null), 0, Integer.MAX_VALUE).items());
        data.put("followUps", followUps.findAllByOwnerId(ownerId).stream()
                .map(f -> followUpService.get(ownerId, f.getId())).toList());
        data.put("meetingNotes", meetingService.list(ownerId, null, null, null));
        data.put("agendaCategories", agendaService.listCategories(ownerId));
        data.put("agendaItems", agendaService.listItems(ownerId, LocalDate.of(1970, 1, 1), LocalDate.of(9999, 12, 31), null));
        data.put("achievements", achievementService.list(ownerId, null, null, null, null));
        data.put("strategicIdeas", ideaService.list(ownerId, null, null, true));
        List<Map<String, Object>> reportData = new ArrayList<>();
        for (Report r : reports.findAllByOwnerIdOrderByCreatedAtDesc(ownerId)) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("report", reportService.get(ownerId, r.getId()).summary());
            entry.put("versions", reportVersions.findAllByReportIdOrderByVersionNumberAsc(r.getId()).stream()
                    .map(v -> Map.of("version", v.getVersionNumber(), "origin", v.getOrigin(), "createdAt",
                            v.getCreatedAt(), "content", v.getContent())).toList());
            reportData.add(entry);
        }
        data.put("reports", reportData);
        audit.record(ownerId, "DATA_EXPORTED", "USER", ownerId);
        return data;
    }

    // ------------------------------------------------------------------ member deletion

    /**
     * Permanently deletes a team member and the personal data linked to them. Records tied to the member are
     * removed (observations, follow-ups, meeting notes, employee reports, role history); the member's names
     * are redacted from free text in other records; pending capture drafts mentioning them are deleted; audit
     * references are detached.
     */
    @Transactional
    public void deleteMemberPermanently(UUID ownerId, UUID memberId, String confirmName) {
        TeamMember member = teamService.require(ownerId, memberId);
        if (confirmName == null || !normalize(confirmName).equals(normalize(member.fullName()))) {
            throw new BadRequestException("confirmation-mismatch", "Type the team member's full name to confirm deletion");
        }
        purgeMember(ownerId, member);
    }

    @Transactional
    public void purgeMember(UUID ownerId, TeamMember member) {
        UUID memberId = member.getId();
        List<TeamMember> others = members.findAllByOwnerId(ownerId).stream().filter(m -> !m.getId().equals(memberId)).toList();
        List<String> names = new ArrayList<>();
        names.add(member.fullName());
        if (member.getDisplayName() != null) {
            names.add(member.getDisplayName());
        }
        boolean firstNameShared = others.stream().anyMatch(o -> normalize(o.getFirstName()).equals(normalize(member.getFirstName())));
        if (!firstNameShared) {
            names.add(member.getFirstName());
        }
        NameRedactor redactor = new NameRedactor(names);

        Set<UUID> affectedIds = new HashSet<>();
        affectedIds.add(memberId);
        List<Observation> memberObservations = observations.findAllByOwnerIdAndTeamMemberId(ownerId, memberId);
        memberObservations.forEach(o -> affectedIds.add(o.getId()));
        List<FollowUp> memberFollowUps = followUps.findAllByOwnerIdAndTeamMemberId(ownerId, memberId);
        memberFollowUps.forEach(f -> affectedIds.add(f.getId()));
        List<MeetingNote> notes = meetingNotes.findAllByOwnerId(ownerId);
        notes.stream().filter(n -> memberId.equals(n.getTeamMemberId())).forEach(n -> affectedIds.add(n.getId()));
        List<Report> allReports = reports.findAllByOwnerId(ownerId);
        allReports.stream().filter(r -> memberId.equals(r.getTeamMemberId())).forEach(r -> affectedIds.add(r.getId()));

        // Redact names from records that are kept.
        for (FollowUp f : followUps.findAllByOwnerId(ownerId)) {
            if (!memberId.equals(f.getTeamMemberId())) {
                f.setTitle(redactor.redact(f.getTitle()));
                f.setDescription(redactor.redact(f.getDescription()));
                f.setCompletionNotes(redactor.redact(f.getCompletionNotes()));
            }
        }
        for (MeetingNote n : notes) {
            if (!memberId.equals(n.getTeamMemberId())) {
                n.setTitle(redactor.redact(n.getTitle()));
                n.setNotes(redactor.redact(n.getNotes()));
                n.setEmployeeFeedback(redactor.redact(n.getEmployeeFeedback()));
                n.setManagerCommitments(redactor.redact(n.getManagerCommitments()));
                n.setAgreedActions(redactor.redact(n.getAgreedActions()));
            }
        }
        for (Observation o : observations.findAllByOwnerId(ownerId)) {
            if (!memberId.equals(o.getTeamMemberId())) {
                o.setTitle(redactor.redact(o.getTitle()));
                o.setOriginalText(redactor.redact(o.getOriginalText()));
                o.setRefinedText(redactor.redact(o.getRefinedText()));
                o.setContext(redactor.redact(o.getContext()));
                o.setBusinessImpact(redactor.redact(o.getBusinessImpact()));
            }
        }
        for (Achievement a : achievements.findAllByOwnerId(ownerId)) {
            a.setTitle(redactor.redact(a.getTitle()));
            a.setDescription(redactor.redact(a.getDescription()));
            a.setProblem(redactor.redact(a.getProblem()));
            a.setChallenges(redactor.redact(a.getChallenges()));
            a.setActions(redactor.redact(a.getActions()));
            a.setTeamContribution(redactor.redact(a.getTeamContribution()));
            a.setManagerContribution(redactor.redact(a.getManagerContribution()));
            a.setResult(redactor.redact(a.getResult()));
            a.setEvidence(redactor.redact(a.getEvidence()));
        }
        for (AgendaItem i : agendaItems.findAllByOwnerId(ownerId)) {
            i.setTitle(redactor.redact(i.getTitle()));
            i.setDescription(redactor.redact(i.getDescription()));
            i.setBusinessImpact(redactor.redact(i.getBusinessImpact()));
            i.setNextAction(redactor.redact(i.getNextAction()));
        }
        for (StrategicIdea idea : ideas.findAllByOwnerId(ownerId)) {
            idea.setTitle(redactor.redact(idea.getTitle()));
            idea.setDescription(redactor.redact(idea.getDescription()));
            idea.setCurrentProblem(redactor.redact(idea.getCurrentProblem()));
            idea.setCurrentState(redactor.redact(idea.getCurrentState()));
            idea.setDesiredState(redactor.redact(idea.getDesiredState()));
            idea.setStrategicObjective(redactor.redact(idea.getStrategicObjective()));
            idea.setExpectedBenefits(redactor.redact(idea.getExpectedBenefits()));
            idea.setDependencies(redactor.redact(idea.getDependencies()));
            idea.setRisks(redactor.redact(idea.getRisks()));
        }
        for (Report r : allReports) {
            if (memberId.equals(r.getTeamMemberId())) {
                continue;
            }
            r.setTitle(redactor.redact(r.getTitle()));
            for (ReportVersion v : reportVersions.findAllByReportIdOrderByVersionNumberAsc(r.getId())) {
                if (redactor.mentions(v.getContent())) {
                    v.setContent(redactor.redact(v.getContent()));
                }
            }
        }
        for (CaptureDraft d : drafts.findAllByOwnerId(ownerId)) {
            if (redactor.mentions(d.getInputText()) || redactor.mentions(d.getProposals())) {
                drafts.delete(d);
            }
        }
        em.flush();

        // Remove records linked to the member; DB cascades cover dependent rows.
        reportRefs.deleteBySourceIds(affectedIds);
        audit.detach(ownerId, affectedIds);
        members.delete(member);
        em.flush();
        em.clear();
        audit.record(ownerId, "TEAM_MEMBER_PERMANENTLY_DELETED", "TEAM_MEMBER", null);
    }

    // ------------------------------------------------------------------ erase / account

    @Transactional
    public void eraseAllContent(UUID ownerId, String password) {
        auth.verifyPassword(ownerId, password);
        for (String entity : List.of("ReportSourceReference r where r.reportId in (select x.id from Report x where x.ownerId = :o)",
                "Report r where r.ownerId = :o", "MeetingNote r where r.ownerId = :o", "AgendaItem r where r.ownerId = :o",
                "FollowUp r where r.ownerId = :o", "Observation r where r.ownerId = :o", "Achievement r where r.ownerId = :o",
                "StrategicIdea r where r.ownerId = :o", "TeamMember r where r.ownerId = :o", "CaptureDraft r where r.ownerId = :o",
                "AiUsageRecord r where r.ownerId = :o")) {
            em.createQuery("delete from " + entity).setParameter("o", ownerId).executeUpdate();
        }
        em.createQuery("delete from AuditEvent a where a.ownerId = :o").setParameter("o", ownerId).executeUpdate();
        audit.record(ownerId, "ALL_CONTENT_ERASED", "USER", ownerId);
    }

    @Transactional
    public void deleteAccount(UUID ownerId, String password) {
        auth.verifyPassword(ownerId, password);
        users.findById(ownerId).ifPresent(users::delete);
    }

    // ------------------------------------------------------------------ retention

    @Transactional
    public int applyMemberRetention(UUID ownerId, int days) {
        Instant before = time.now().minus(java.time.Duration.ofDays(days));
        List<TeamMember> expired = members.findArchivedBefore(ownerId, before);
        for (TeamMember m : expired) {
            purgeMember(ownerId, members.findById(m.getId()).orElseThrow());
        }
        return expired.size();
    }

    @Transactional
    public int applyReportRetention(UUID ownerId, int days) {
        Instant before = time.now().minus(java.time.Duration.ofDays(days));
        List<Report> expired = reports.findArchivedBefore(ownerId, before);
        reports.deleteAll(expired);
        return expired.size();
    }

    private static String normalize(String s) {
        return Normalizer.normalize(Objects.requireNonNullElse(s, "").trim().replaceAll("\\s+", " "),
                Normalizer.Form.NFC).toLowerCase(Locale.forLanguageTag("tr-TR"));
    }
}
