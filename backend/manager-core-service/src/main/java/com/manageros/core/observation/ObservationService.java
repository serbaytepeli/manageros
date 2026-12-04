package com.manageros.core.observation;

import com.manageros.core.common.api.PageResponse;
import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.idempotency.IdempotencyService;
import com.manageros.core.common.time.TimeService;
import com.manageros.core.competency.Competency;
import com.manageros.core.competency.CompetencyService;
import com.manageros.core.observation.ObservationDtos.CoverageResponse;
import com.manageros.core.observation.ObservationDtos.ObservationRequest;
import com.manageros.core.observation.ObservationDtos.ObservationResponse;
import com.manageros.core.team.TeamMember;
import com.manageros.core.team.TeamService;
import com.manageros.core.user.PreferencesService;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ObservationService {

    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final LocalDate MIN_DATE = LocalDate.of(1970, 1, 1);
    private static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);

    public record Filter(UUID teamMemberId, Observation.Sentiment sentiment, UUID competencyId, Integer year,
                         Integer month, LocalDate from, LocalDate to, String query) {
    }

    private final ObservationRepository repository;
    private final TeamService team;
    private final CompetencyService competencies;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final TimeService time;
    private final PreferencesService preferences;

    public ObservationService(ObservationRepository repository, TeamService team, CompetencyService competencies,
                              IdempotencyService idempotency, AuditService audit, TimeService time,
                              PreferencesService preferences) {
        this.repository = repository;
        this.team = team;
        this.competencies = competencies;
        this.idempotency = idempotency;
        this.audit = audit;
        this.time = time;
        this.preferences = preferences;
    }

    @Transactional(readOnly = true)
    public PageResponse<ObservationResponse> search(UUID ownerId, Filter f, int page, int size) {
        List<Observation> found = filter(ownerId, f);
        Map<UUID, String> names = names(ownerId, found.stream().map(Observation::getTeamMemberId).toList());
        List<ObservationResponse> mapped = found.stream()
                .map(o -> ObservationResponse.from(o, names.get(o.getTeamMemberId()))).toList();
        return PageResponse.ofList(mapped, page, size);
    }

    @Transactional(readOnly = true)
    public List<Observation> filter(UUID ownerId, Filter f) {
        LocalDate from = f.from() != null ? f.from() : MIN_DATE;
        LocalDate to = f.to() != null ? f.to() : MAX_DATE;
        if (f.year() != null) {
            if (f.month() != null) {
                if (f.month() < 1 || f.month() > 12) {
                    throw new BadRequestException("invalid-month", "Month must be between 1 and 12");
                }
                YearMonth ym = YearMonth.of(f.year(), f.month());
                from = max(from, ym.atDay(1));
                to = min(to, ym.atEndOfMonth());
            } else {
                from = max(from, LocalDate.of(f.year(), 1, 1));
                to = min(to, LocalDate.of(f.year(), 12, 31));
            }
        } else if (f.month() != null) {
            throw new BadRequestException("month-requires-year", "Month filter requires a year");
        }
        if (from.isAfter(to)) {
            throw new BadRequestException("invalid-date-range", "Start date must not be after end date");
        }
        String q = f.query() == null || f.query().isBlank() ? null : f.query().trim().toLowerCase(TR);
        return repository.search(ownerId, f.teamMemberId(), from, to).stream()
                .filter(o -> f.sentiment() == null || o.getSentiment() == f.sentiment())
                .filter(o -> f.competencyId() == null || o.getCompetencyIds().contains(f.competencyId()))
                .filter(o -> q == null || searchable(o).contains(q))
                .toList();
    }

    private static String searchable(Observation o) {
        return String.join(" ", nz(o.getTitle()), nz(o.getOriginalText()), nz(o.getRefinedText()),
                nz(o.getContext()), nz(o.getBusinessImpact()), nz(o.getProjectReference())).toLowerCase(TR);
    }

    @Transactional(readOnly = true)
    public ObservationResponse get(UUID ownerId, UUID id) {
        Observation o = require(ownerId, id);
        return ObservationResponse.from(o, team.require(ownerId, o.getTeamMemberId()).preferredName());
    }

    @Transactional
    public ObservationResponse create(UUID ownerId, ObservationRequest r, String idempotencyKey) {
        return idempotency.execute(ownerId, idempotencyKey, "observation.create", r, ObservationResponse.class,
                () -> createInternal(ownerId, r, Observation.Source.MANUAL));
    }

    /** Used by Smart Capture and meeting workflows inside their own transaction. */
    @Transactional
    public ObservationResponse createInternal(UUID ownerId, ObservationRequest r, Observation.Source source) {
        TeamMember member = team.require(ownerId, r.teamMemberId());
        Set<UUID> competencyIds = competencies.validateForAssignment(ownerId, r.competencyIds(), member.getRole(), Set.of());
        Observation o = new Observation(ownerId, member.getId(), source);
        apply(o, r);
        o.setCompetencyIds(competencyIds);
        repository.save(o);
        repository.flush();
        audit.record(ownerId, "OBSERVATION_CREATED", "OBSERVATION", o.getId());
        return ObservationResponse.from(o, member.preferredName());
    }

    @Transactional
    public ObservationResponse update(UUID ownerId, UUID id, ObservationRequest r) {
        Observation o = require(ownerId, id);
        ConflictException.checkVersion(r.version(), o.getVersion());
        TeamMember member = team.require(ownerId, r.teamMemberId());
        Set<UUID> competencyIds = competencies.validateForAssignment(ownerId, r.competencyIds(), member.getRole(),
                new HashSet<>(o.getCompetencyIds()));
        o.setTeamMemberId(member.getId());
        apply(o, r);
        o.setCompetencyIds(competencyIds);
        repository.flush();
        return ObservationResponse.from(o, member.preferredName());
    }

    @Transactional
    public void delete(UUID ownerId, UUID id) {
        Observation o = require(ownerId, id);
        repository.delete(o);
        audit.record(ownerId, "OBSERVATION_DELETED", "OBSERVATION", id);
    }

    @Transactional(readOnly = true)
    public CoverageResponse coverage(UUID ownerId, UUID memberId, LocalDate from, LocalDate to) {
        TeamMember member = team.require(ownerId, memberId);
        LocalDate end = to != null ? to : time.today(preferences.zone(ownerId));
        LocalDate start = from != null ? from : end.minusMonths(12).plusDays(1);
        if (start.isAfter(end)) {
            throw new BadRequestException("invalid-date-range", "Start date must not be after end date");
        }
        List<Observation> list = repository.search(ownerId, memberId, start, end);
        List<UUID> applicable = competencies.entities(ownerId).stream()
                .filter(c -> !c.isArchived() && c.appliesTo(member.getRole())).map(Competency::getId).toList();
        return CoverageAnalyzer.analyze(memberId, start, end, list, applicable);
    }

    @Transactional(readOnly = true)
    public List<Observation> forReport(UUID ownerId, UUID memberId, LocalDate from, LocalDate to) {
        return repository.search(ownerId, memberId, from, to);
    }

    @Transactional(readOnly = true)
    public List<ObservationResponse> recent(UUID ownerId, int limit) {
        List<Observation> list = repository.findAllByOwnerIdOrderByObservedOnDescCreatedAtDesc(ownerId, PageRequest.of(0, limit));
        Map<UUID, String> names = names(ownerId, list.stream().map(Observation::getTeamMemberId).toList());
        return list.stream().map(o -> ObservationResponse.from(o, names.get(o.getTeamMemberId()))).toList();
    }

    @Transactional(readOnly = true)
    public Map<UUID, LocalDate> lastObservationDates(UUID ownerId) {
        Map<UUID, LocalDate> result = new HashMap<>();
        for (Object[] row : repository.lastObservationDates(ownerId)) {
            result.put((UUID) row[0], (LocalDate) row[1]);
        }
        return result;
    }

    @Transactional(readOnly = true)
    public boolean exists(UUID ownerId, UUID id) {
        return repository.existsByIdAndOwnerId(id, ownerId);
    }

    private Observation require(UUID ownerId, UUID id) {
        return repository.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("observation"));
    }

    private Map<UUID, String> names(UUID ownerId, Collection<UUID> ids) {
        Map<UUID, String> names = new HashMap<>();
        team.byIds(ownerId, new HashSet<>(ids)).forEach((id, m) -> names.put(id, m.preferredName()));
        return names;
    }

    private static void apply(Observation o, ObservationRequest r) {
        o.setObservedOn(r.observedOn());
        o.setTitle(r.title().trim());
        o.setOriginalText(r.originalText().trim());
        o.setRefinedText(blank(r.refinedText()));
        o.setSentiment(r.sentiment());
        o.setProjectReference(blank(r.projectReference()));
        o.setContext(blank(r.context()));
        o.setBusinessImpact(blank(r.businessImpact()));
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
