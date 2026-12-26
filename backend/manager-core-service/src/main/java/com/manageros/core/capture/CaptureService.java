package com.manageros.core.capture;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.manageros.core.achievement.AchievementService;
import com.manageros.core.agenda.AgendaCategory;
import com.manageros.core.agenda.AgendaService;
import com.manageros.core.ai.AiContracts;
import com.manageros.core.ai.AiGateway;
import com.manageros.core.ai.AiProperties;
import com.manageros.core.ai.AiServiceClient;
import com.manageros.core.ai.Pseudonymizer;
import com.manageros.core.capture.CaptureDtos.AnalyzeRequest;
import com.manageros.core.capture.CaptureDtos.ConfirmRecord;
import com.manageros.core.capture.CaptureDtos.ConfirmRequest;
import com.manageros.core.capture.CaptureDtos.ConfirmResponse;
import com.manageros.core.capture.CaptureDtos.CreatedRecord;
import com.manageros.core.capture.CaptureDtos.DraftResponse;
import com.manageros.core.capture.CaptureDtos.MemberCandidate;
import com.manageros.core.capture.CaptureDtos.Proposal;
import com.manageros.core.capture.CaptureDtos.RecordType;
import com.manageros.core.capture.CaptureDtos.TranscriptionResponse;
import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.crypto.Hashing;
import com.manageros.core.common.error.ApiException;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.i18n.Labels;
import com.manageros.core.common.idempotency.IdempotencyService;
import com.manageros.core.common.time.TimeService;
import com.manageros.core.competency.Competency;
import com.manageros.core.competency.CompetencyService;
import com.manageros.core.capture.CaptureDtos.FollowUpCandidate;
import com.manageros.core.followup.FollowUpDtos.CompleteRequest;
import com.manageros.core.followup.FollowUpDtos.FollowUpResponse;
import com.manageros.core.followup.FollowUpDtos.RescheduleRequest;
import com.manageros.core.followup.FollowUpService;
import com.manageros.core.meeting.MeetingNote;
import com.manageros.core.meeting.MeetingNoteService;
import com.manageros.core.observation.Observation;
import com.manageros.core.observation.ObservationService;
import com.manageros.core.strategy.StrategicIdeaService;
import com.manageros.core.team.TeamMember;
import com.manageros.core.team.TeamService;
import com.manageros.core.user.PreferencesService;
import com.manageros.core.user.UserPreferences;
import java.io.IOException;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Smart Capture: one natural-language input → several proposed records. Proposals are only suggestions;
 * nothing becomes a record until the manager confirms, and confirmation of all selected records happens in
 * a single transaction protected by an idempotency key.
 */
@Service
public class CaptureService {

    private static final Pattern AMBIGUOUS_TOKEN = Pattern.compile("AMBIGUOUS_PERSON_\\d+");
    private static final Set<String> SENTIMENTS = Set.of("POSITIVE", "NEGATIVE", "NEUTRAL");
    private static final Set<String> PRIORITIES = Set.of("NORMAL", "HIGH", "CRITICAL");
    private static final Set<String> HORIZONS = Set.of("THREE_TO_SIX_MONTHS", "ONE_YEAR", "ONE_TO_THREE_YEARS");
    /**
     * Open follow-up titles are sent to the AI only when the note looks like it completes or reschedules one
     * (data minimisation). Stems are matched on accent-folded, lower-cased text.
     */
    private static final List<String> FOLLOW_UP_REFERENCE_HINTS = List.of("tamamland", "tamamladi", "tamamladik",
            "bitti", "bitirdi", "bitirildi", "halledildi", "hallettik", "kapandi", "kapatildi", "cozuldu", "yapildi",
            "gonderildi", "onaylandi", "otele", "ertele", "kaydir", "uzat", "sonraya al", "done", "complete",
            "finished", "closed", "resolved", "postpone", "reschedule", "push", "move");
    private static final int MAX_FOLLOW_UP_REFS = 60;
    private static final Set<RecordType> FOLLOW_UP_ACTIONS = Set.of(RecordType.COMPLETE_FOLLOW_UP, RecordType.RESCHEDULE_FOLLOW_UP);
    private static final Set<String> MIME_TYPES = Set.of("audio/m4a", "audio/x-m4a", "audio/mp4", "audio/aac",
            "audio/mpeg", "audio/wav", "audio/x-wav", "audio/webm", "audio/3gpp", "audio/ogg");

    private final CaptureDraftRepository drafts;
    private final AiGateway gateway;
    private final AiServiceClient client;
    private final AiProperties aiProperties;
    private final TeamService team;
    private final CompetencyService competencies;
    private final AgendaService agenda;
    private final ObservationService observations;
    private final FollowUpService followUps;
    private final AchievementService achievements;
    private final StrategicIdeaService ideas;
    private final MeetingNoteService meetings;
    private final PreferencesService preferences;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final TimeService time;
    private final ObjectMapper mapper;

    public CaptureService(CaptureDraftRepository drafts, AiGateway gateway, AiServiceClient client,
                          AiProperties aiProperties, TeamService team, CompetencyService competencies,
                          AgendaService agenda, ObservationService observations, FollowUpService followUps,
                          AchievementService achievements, StrategicIdeaService ideas, MeetingNoteService meetings,
                          PreferencesService preferences, IdempotencyService idempotency, AuditService audit,
                          TimeService time, ObjectMapper mapper) {
        this.drafts = drafts;
        this.gateway = gateway;
        this.client = client;
        this.aiProperties = aiProperties;
        this.team = team;
        this.competencies = competencies;
        this.agenda = agenda;
        this.observations = observations;
        this.followUps = followUps;
        this.achievements = achievements;
        this.ideas = ideas;
        this.meetings = meetings;
        this.preferences = preferences;
        this.idempotency = idempotency;
        this.audit = audit;
        this.time = time;
        this.mapper = mapper;
    }

    // ------------------------------------------------------------------ analyse

    @Transactional
    public DraftResponse analyze(UUID ownerId, AnalyzeRequest request, String idempotencyKey) {
        return idempotency.execute(ownerId, idempotencyKey, "capture.analyze", request, DraftResponse.class,
                () -> analyzeInternal(ownerId, request));
    }

    private DraftResponse analyzeInternal(UUID ownerId, AnalyzeRequest request) {
        String text = request.text().trim();
        if (text.length() > aiProperties.maxCaptureChars()) {
            throw new BadRequestException("capture-too-long", "Capture text is too long");
        }
        AiContracts.ProviderInfo info = gateway.ensureAllowed(ownerId, false);
        UserPreferences prefs = preferences.getEntity(ownerId);
        String language = request.language() != null ? request.language() : prefs.getLanguage();
        ZoneId zone = TimeService.zoneOrDefault(prefs.getTimeZone());
        LocalDate today = time.today(zone);

        List<TeamMember> active = team.active(ownerId);
        // "Görev ata" on a member's page: the member must be an active member of this manager's team.
        TeamMember assignee = null;
        if (request.teamMemberId() != null) {
            assignee = active.stream().filter(m -> m.getId().equals(request.teamMemberId())).findFirst()
                    .orElseThrow(() -> NotFoundException.of("team-member"));
        }
        Pseudonymizer pseudo = new Pseudonymizer(active);
        List<AiContracts.RosterEntry> roster = active.stream()
                .map(m -> new AiContracts.RosterEntry(pseudo.aliasOf(m.getId()), m.getRole().name(), m.getSeniority().name()))
                .toList();
        Map<String, Competency> competencyKeys = new HashMap<>();
        List<AiContracts.LabelledKey> competencyList = new ArrayList<>();
        int k = 0;
        for (Competency c : competencies.entities(ownerId)) {
            if (c.isArchived()) {
                continue;
            }
            String key = "K" + (++k);
            competencyKeys.put(key, c);
            competencyList.add(new AiContracts.LabelledKey(key, c.getName() != null ? c.getName() : Labels.of(c.getCode(), language),
                    c.getApplicableRole() == null ? null : c.getApplicableRole().name()));
        }
        Map<String, AgendaCategory> categoryKeys = new HashMap<>();
        List<AiContracts.LabelledKey> categoryList = new ArrayList<>();
        int ci = 0;
        for (AgendaCategory c : agenda.categoryEntities(ownerId)) {
            if (!c.isEnabled()) {
                continue;
            }
            String key = "C" + (++ci);
            categoryKeys.put(key, c);
            categoryList.add(new AiContracts.LabelledKey(key, c.getName() != null ? c.getName()
                    : Labels.of(c.getCode(), language), c.getCode()));
        }
        String pseudonymized = pseudo.pseudonymize(text);
        Map<String, FollowUpResponse> followUpKeys = new HashMap<>();
        List<AiContracts.FollowUpRef> followUpRefs = new ArrayList<>();
        if (mentionsExistingFollowUp(text)) {
            int fi = 0;
            for (FollowUpResponse f : followUps.openFollowUps(ownerId)) {
                if (fi >= MAX_FOLLOW_UP_REFS) {
                    break;
                }
                String key = "F" + (++fi);
                followUpKeys.put(key, f);
                followUpRefs.add(new AiContracts.FollowUpRef(key, pseudo.pseudonymize(f.title()),
                        f.teamMemberId() == null ? null : pseudo.aliasOf(f.teamMemberId()), f.dueDate()));
            }
        }
        AiContracts.CaptureRequest aiRequest = new AiContracts.CaptureRequest(language, today, zone.getId(),
                pseudonymized, roster, competencyList, categoryList, followUpRefs);
        AiContracts.CaptureResponse response = gateway.execute(ownerId, "SMART_CAPTURE",
                Hashing.sha256Hex(pseudonymized), () -> client.extract(aiRequest), AiContracts.CaptureResponse::usage);
        if (response.records() == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "ai-invalid-output", "The AI response contained no records");
        }
        List<Proposal> proposals = new ArrayList<>();
        int index = 0;
        Map<UUID, TeamMember> memberById = new HashMap<>();
        active.forEach(m -> memberById.put(m.getId(), m));
        AgendaCategory defaultCategory = agenda.categoryEntities(ownerId).stream()
                .filter(c -> "PROJECT_STATUS".equals(c.getCode()) && c.isEnabled()).findFirst()
                .orElse(categoryKeys.values().stream().findFirst().orElse(null));
        for (AiContracts.ProposedRecord r : response.records()) {
            Proposal p = toProposal("p" + (++index), r, pseudo, memberById, competencyKeys, categoryKeys,
                    defaultCategory, today, followUpKeys, zone, prefs.getDefaultReminderTime());
            if (p != null) {
                proposals.add(assignee == null ? p : forMember(p, new CaptureDtos.TeamMemberRef(assignee.getId(),
                        assignee.preferredName())));
            }
        }
        CaptureDraft draft = new CaptureDraft(ownerId, text, language, time.now(), time.now().plus(Duration.ofDays(7)));
        draft.setProposals(toJson(proposals));
        boolean simulated = response.usage() != null ? response.usage().simulated() : info.simulated();
        draft.setSimulated(simulated);
        draft.setAiProvider(response.usage() == null ? info.provider() : response.usage().provider());
        draft.setAiModel(response.usage() == null ? info.model() : response.usage().model());
        draft.setPromptVersion(response.promptVersion());
        drafts.saveAndFlush(draft);
        return toResponse(draft, proposals);
    }

    Proposal toProposal(String id, AiContracts.ProposedRecord r, Pseudonymizer pseudo, Map<UUID, TeamMember> members,
                        Map<String, Competency> competencyKeys, Map<String, AgendaCategory> categoryKeys,
                        AgendaCategory defaultCategory, LocalDate today, Map<String, FollowUpResponse> followUpKeys,
                        ZoneId zone, LocalTime defaultReminderTime) {
        RecordType type;
        try {
            type = RecordType.valueOf(String.valueOf(r.type()).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null; // unknown record types from the model are dropped, never guessed
        }
        Set<String> clarifications = new LinkedHashSet<>(r.clarifications() == null ? List.of() : r.clarifications());
        UUID memberId = pseudo.memberFor(r.employeeAlias());
        if (memberId != null && !members.containsKey(memberId)) {
            memberId = null;
        }
        List<MemberCandidate> candidates = new ArrayList<>();
        List<UUID> ambiguous = pseudo.ambiguousCandidates(r.employeeAlias());
        if (memberId == null && ambiguous.isEmpty()) {
            Matcher m = AMBIGUOUS_TOKEN.matcher(Objects.requireNonNullElse(r.sourceText(), ""));
            if (m.find()) {
                ambiguous = pseudo.ambiguousCandidates(m.group());
            }
        }
        if (!ambiguous.isEmpty()) {
            ambiguous.forEach(c -> candidates.add(new MemberCandidate(c, members.containsKey(c) ? members.get(c).preferredName() : null)));
            clarifications.add("AMBIGUOUS_EMPLOYEE");
            memberId = null;
        }
        String unresolved = null;
        if (memberId == null && ambiguous.isEmpty() && r.employeeMention() != null && !r.employeeMention().isBlank()) {
            unresolved = r.employeeMention().trim();
            clarifications.add("UNKNOWN_EMPLOYEE");
        }
        if (memberId == null && (type == RecordType.OBSERVATION)) {
            clarifications.add("EMPLOYEE_REQUIRED");
        }
        TeamMember member = memberId == null ? null : members.get(memberId);
        List<UUID> competencyIds = new ArrayList<>();
        if (r.competencyKeys() != null) {
            for (String key : r.competencyKeys()) {
                Competency c = competencyKeys.get(key);
                if (c != null && (member == null || c.appliesTo(member.getRole()))) {
                    competencyIds.add(c.getId());
                }
            }
        }
        LocalDate dueDate = r.dueDate();
        if (r.dateAmbiguous() || (dueDate == null && r.dueDateText() != null && !r.dueDateText().isBlank())) {
            dueDate = null; // never silently assign an uncertain deadline
            clarifications.add("AMBIGUOUS_DATE");
        } else if (dueDate != null && dueDate.isBefore(today)
                && (type == RecordType.FOLLOW_UP || type == RecordType.RESCHEDULE_FOLLOW_UP)) {
            clarifications.add("DATE_IN_PAST");
        }
        if (type == RecordType.RESCHEDULE_FOLLOW_UP && dueDate == null) {
            clarifications.add("AMBIGUOUS_DATE");
        }
        FollowUpCandidate target = null;
        List<FollowUpCandidate> followUpCandidates = new ArrayList<>();
        if (FOLLOW_UP_ACTIONS.contains(type)) {
            FollowUpResponse t = r.targetFollowUpKey() == null ? null : followUpKeys.get(r.targetFollowUpKey());
            if (t != null) {
                target = candidate(t);
            } else {
                if (r.candidateFollowUpKeys() != null) {
                    r.candidateFollowUpKeys().stream().map(followUpKeys::get).filter(Objects::nonNull).distinct()
                            .limit(5).forEach(f -> followUpCandidates.add(candidate(f)));
                }
                clarifications.add(followUpCandidates.size() > 1 ? "AMBIGUOUS_FOLLOW_UP" : "FOLLOW_UP_NOT_FOUND");
            }
            // The person is implied by the follow-up itself; an unknown mention must not block the action.
            clarifications.remove("UNKNOWN_EMPLOYEE");
            clarifications.remove("EMPLOYEE_REQUIRED");
            clarifications.remove("TITLE_REQUIRED");
        }
        // A reminder is a wall-clock time in the manager's time zone; it is only set when it was asked for.
        Instant reminderAt = null;
        if (r.reminderDate() != null && r.reminderTime() != null
                && (type == RecordType.FOLLOW_UP || type == RecordType.RESCHEDULE_FOLLOW_UP)) {
            try {
                reminderAt = r.reminderDate().atTime(LocalTime.parse(r.reminderTime())).atZone(zone).toInstant();
                if (!reminderAt.isAfter(time.now())) {
                    clarifications.add("REMINDER_IN_PAST");
                    reminderAt = null;
                }
            } catch (DateTimeParseException e) {
                clarifications.add("AMBIGUOUS_REMINDER");
            }
        }
        // Asked for a reminder on a day but gave no time: use the manager's default reminder time (Settings,
        // 09:00 unless changed). The proposal says so (REMINDER_DEFAULT_TIME) and the app shows the time before
        // saving. If that time has already passed, keep the day and ask for a time instead.
        boolean timeMissing = r.reminderDate() != null && r.reminderTime() == null
                && clarifications.contains("REMINDER_TIME_REQUIRED")
                && (type == RecordType.FOLLOW_UP || type == RecordType.RESCHEDULE_FOLLOW_UP);
        if (timeMissing && reminderAt == null && defaultReminderTime != null) {
            Instant atDefault = r.reminderDate().atTime(defaultReminderTime).atZone(zone).toInstant();
            if (atDefault.isAfter(time.now())) {
                reminderAt = atDefault;
                clarifications.remove("REMINDER_TIME_REQUIRED");
                clarifications.add("REMINDER_DEFAULT_TIME");
            }
        }
        LocalDate reminderDate = timeMissing && reminderAt == null ? r.reminderDate() : null;
        String sentiment = r.sentiment() != null && SENTIMENTS.contains(r.sentiment()) ? r.sentiment()
                : type == RecordType.OBSERVATION ? "NEUTRAL" : null;
        String priority = r.priority() != null && PRIORITIES.contains(r.priority()) ? r.priority() : "NORMAL";
        AgendaCategory category = r.agendaCategoryKey() == null ? null : categoryKeys.get(r.agendaCategoryKey());
        if (category == null && type == RecordType.AGENDA_ITEM) {
            category = defaultCategory;
        }
        String horizon = r.timeHorizon() != null && HORIZONS.contains(r.timeHorizon()) ? r.timeHorizon()
                : type == RecordType.STRATEGIC_IDEA ? "ONE_YEAR" : null;
        List<String> impact = r.impactCategories() == null ? List.of() : r.impactCategories().stream()
                .filter(c -> {
                    try {
                        com.manageros.core.achievement.Achievement.ImpactCategory.valueOf(c);
                        return true;
                    } catch (IllegalArgumentException e) {
                        return false;
                    }
                }).toList();
        double confidence = r.confidence() == null ? 0.5 : Math.max(0, Math.min(1, r.confidence()));
        String title = pseudo.reidentify(truncate(Objects.requireNonNullElse(r.title(), ""), 200)).trim();
        if (title.isEmpty() && !FOLLOW_UP_ACTIONS.contains(type)) {
            clarifications.add("TITLE_REQUIRED");
        }
        return new Proposal(id, type, title, pseudo.reidentify(r.description()), pseudo.reidentify(r.sourceText()),
                memberId, member == null ? null : member.preferredName(), candidates, unresolved, sentiment,
                competencyIds, dueDate, r.dueDateText(), priority, truncate(r.projectReference(), 200), impact,
                category == null ? null : category.getId(), horizon, confidence, CaptureDtos.asksSomething(clarifications),
                List.copyOf(clarifications), reminderAt, truncate(pseudo.reidentify(r.reminderText()), 200), target,
                followUpCandidates, reminderDate);
    }

    private static final Set<RecordType> PERSONAL = EnumSet.of(RecordType.FOLLOW_UP, RecordType.OBSERVATION,
            RecordType.MEETING_NOTE);

    /**
     * Applies the "task for this member" context: a record that names nobody belongs to the member, and a note
     * that was unclear between task and observation is a task. A record that names someone else keeps that
     * person, and an unknown or ambiguous name still asks.
     */
    static Proposal forMember(Proposal p, CaptureDtos.TeamMemberRef member) {
        boolean namesNobody = p.teamMemberId() == null && p.candidateMembers().isEmpty() && p.unresolvedMention() == null;
        boolean unclear = p.clarifications().contains("INTENT_UNCLEAR");
        if (!PERSONAL.contains(p.type()) || !(namesNobody || unclear)) {
            return p;
        }
        if (!namesNobody) {
            // Named someone (possibly this member) but the intent was unclear: only the type is decided.
            List<String> rest = new ArrayList<>(p.clarifications());
            rest.remove("INTENT_UNCLEAR");
            boolean toTask = p.type() == RecordType.OBSERVATION || p.type() == RecordType.FOLLOW_UP;
            if (p.teamMemberId() == null || !toTask) {
                return p;
            }
            return p.withAssignee(new CaptureDtos.TeamMemberRef(p.teamMemberId(), p.teamMemberName()),
                    RecordType.FOLLOW_UP, Math.max(p.confidence(), 0.75), rest);
        }
        List<String> rest = new ArrayList<>(p.clarifications());
        rest.remove("EMPLOYEE_REQUIRED");
        RecordType type = p.type();
        double confidence = p.confidence();
        if (unclear || type == RecordType.FOLLOW_UP) {
            rest.remove("INTENT_UNCLEAR");
            type = RecordType.FOLLOW_UP;
            // The manager chose "assign a task" for this person, so a task is what was meant.
            confidence = Math.max(confidence, 0.75);
        }
        return p.withAssignee(member, type, confidence, rest);
    }

    private static FollowUpCandidate candidate(FollowUpResponse f) {
        return new FollowUpCandidate(f.id(), f.title(), f.teamMemberName(), f.dueDate());
    }

    /** True when the note may complete or reschedule an existing follow-up (see FOLLOW_UP_REFERENCE_HINTS). */
    static boolean mentionsExistingFollowUp(String text) {
        String folded = Normalizer.normalize(text.replace('I', 'ı').replace('İ', 'i').toLowerCase(Locale.forLanguageTag("tr"))
                .replace('ı', 'i'), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return FOLLOW_UP_REFERENCE_HINTS.stream().anyMatch(folded::contains);
    }

    // ------------------------------------------------------------------ confirm

    @Transactional
    public ConfirmResponse confirm(UUID ownerId, UUID draftId, ConfirmRequest request, String idempotencyKey) {
        return idempotency.execute(ownerId, idempotencyKey, "capture.confirm:" + draftId, request, ConfirmResponse.class, () -> {
            CaptureDraft draft = requireDraft(ownerId, draftId);
            if (draft.getStatus() != CaptureDraft.Status.PENDING_REVIEW) {
                throw new ConflictException("draft-not-pending", "This capture has already been confirmed or discarded");
            }
            if (draft.getExpiresAt().isBefore(time.now())) {
                throw new ConflictException("draft-expired", "This capture has expired; analyse it again");
            }
            List<CreatedRecord> created = new ArrayList<>();
            for (ConfirmRecord record : request.records()) {
                created.add(persist(ownerId, record));
            }
            draft.setStatus(CaptureDraft.Status.CONFIRMED);
            draft.setConfirmedAt(time.now());
            drafts.flush();
            audit.record(ownerId, "SMART_CAPTURE_CONFIRMED", "SMART_CAPTURE", draftId);
            return new ConfirmResponse(draftId, created);
        });
    }

    private CreatedRecord persist(UUID ownerId, ConfirmRecord r) {
        return switch (r.type()) {
            case OBSERVATION -> {
                var o = observations.createInternal(ownerId, require(r.observation(), r.type()), Observation.Source.SMART_CAPTURE);
                yield new CreatedRecord(r.type(), o.id(), r.proposalId(), o.title());
            }
            case FOLLOW_UP -> {
                var f = followUps.createInternal(ownerId, require(r.followUp(), r.type()));
                yield new CreatedRecord(r.type(), f.id(), r.proposalId(), f.title());
            }
            case AGENDA_ITEM -> {
                var a = agenda.createInternal(ownerId, require(r.agendaItem(), r.type()));
                yield new CreatedRecord(r.type(), a.id(), r.proposalId(), a.title());
            }
            case ACHIEVEMENT -> {
                var a = achievements.createInternal(ownerId, require(r.achievement(), r.type()), null);
                yield new CreatedRecord(r.type(), a.id(), r.proposalId(), a.title());
            }
            case STRATEGIC_IDEA -> {
                var i = ideas.createInternal(ownerId, require(r.strategicIdea(), r.type()));
                yield new CreatedRecord(r.type(), i.id(), r.proposalId(), i.title());
            }
            case MEETING_NOTE -> {
                var m = meetings.createInternal(ownerId, require(r.meetingNote(), r.type()), MeetingNote.Source.SMART_CAPTURE);
                yield new CreatedRecord(r.type(), m.id(), r.proposalId(), m.title());
            }
            case COMPLETE_FOLLOW_UP -> {
                // Ownership is enforced by FollowUpService.require(ownerId, id): another user's id is a 404.
                var action = require(r.followUpAction(), r.type());
                var f = followUps.complete(ownerId, action.followUpId(), new CompleteRequest(null, null));
                yield new CreatedRecord(r.type(), f.id(), r.proposalId(), f.title());
            }
            case RESCHEDULE_FOLLOW_UP -> {
                var action = require(r.followUpAction(), r.type());
                if (action.dueDate() == null) {
                    throw new BadRequestException("due-date-required", "A new due date is required to reschedule");
                }
                var current = followUps.require(ownerId, action.followUpId());
                Instant reminder = action.reminderAt() != null ? action.reminderAt() : current.getReminderAt();
                var f = followUps.reschedule(ownerId, action.followUpId(),
                        new RescheduleRequest(action.dueDate(), reminder, null, null));
                yield new CreatedRecord(r.type(), f.id(), r.proposalId(), f.title());
            }
        };
    }

    private static <T> T require(T payload, RecordType type) {
        if (payload == null) {
            throw new BadRequestException("record-payload-missing", "Missing payload for record type " + type);
        }
        return payload;
    }

    @Transactional
    public DraftResponse discard(UUID ownerId, UUID draftId) {
        CaptureDraft draft = requireDraft(ownerId, draftId);
        if (draft.getStatus() == CaptureDraft.Status.PENDING_REVIEW) {
            draft.setStatus(CaptureDraft.Status.DISCARDED);
        }
        drafts.flush();
        return toResponse(draft, readProposals(draft));
    }

    @Transactional(readOnly = true)
    public DraftResponse get(UUID ownerId, UUID draftId) {
        CaptureDraft draft = requireDraft(ownerId, draftId);
        return toResponse(draft, readProposals(draft));
    }

    // ------------------------------------------------------------------ speech

    /** Audio is processed in memory only and never persisted by ManagerOS. */
    public TranscriptionResponse transcribe(UUID ownerId, MultipartFile audio, String language) {
        if (audio == null || audio.isEmpty()) {
            throw new BadRequestException("audio-required", "Audio file is required");
        }
        if (audio.getSize() > aiProperties.maxAudioBytes()) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "audio-too-large", "Audio recording is too large");
        }
        String mime = audio.getContentType() == null ? "" : audio.getContentType().toLowerCase(Locale.ROOT);
        if (!MIME_TYPES.contains(mime)) {
            throw new BadRequestException("unsupported-audio", "Unsupported audio format");
        }
        AiContracts.ProviderInfo info = gateway.ensureAllowed(ownerId, true);
        byte[] bytes;
        try {
            bytes = audio.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("audio-unreadable", "Audio could not be read");
        }
        String lang = language == null ? preferences.getEntity(ownerId).getLanguage() : language;
        AiContracts.TranscribeResponse response = gateway.execute(ownerId, "SPEECH_TO_TEXT", Hashing.sha256Hex(bytes),
                () -> client.transcribe(new AiContracts.TranscribeRequest(Base64.getEncoder().encodeToString(bytes), mime, lang)),
                AiContracts.TranscribeResponse::usage);
        return new TranscriptionResponse(response.text(), response.usage() != null && response.usage().simulated(),
                info.speechProvider());
    }

    // ------------------------------------------------------------------ helpers

    private CaptureDraft requireDraft(UUID ownerId, UUID id) {
        return drafts.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("capture-draft"));
    }

    private DraftResponse toResponse(CaptureDraft d, List<Proposal> proposals) {
        return new DraftResponse(d.getId(), d.getStatus().name(), d.getInputText(), d.getLanguage(), proposals,
                d.isSimulated(), d.getAiProvider(), d.getAiModel(), d.getCreatedAt(), d.getExpiresAt());
    }

    private List<Proposal> readProposals(CaptureDraft d) {
        if (d.getProposals() == null) {
            return List.of();
        }
        try {
            return mapper.readValue(d.getProposals(), new TypeReference<List<Proposal>>() { });
        } catch (JacksonException e) {
            throw new IllegalStateException("Stored proposals are unreadable", e);
        }
    }

    private String toJson(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String truncate(String s, int max) {
        return s == null ? null : s.length() <= max ? s : s.substring(0, max);
    }
}
