package com.manageros.core.followup;

import com.manageros.core.common.api.PageResponse;
import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.idempotency.IdempotencyService;
import com.manageros.core.common.time.TimeService;
import com.manageros.core.followup.FollowUpDtos.CompleteRequest;
import com.manageros.core.followup.FollowUpDtos.FollowUpCounts;
import com.manageros.core.followup.FollowUpDtos.FollowUpDetailResponse;
import com.manageros.core.followup.FollowUpDtos.FollowUpRequest;
import com.manageros.core.followup.FollowUpDtos.FollowUpResponse;
import com.manageros.core.followup.FollowUpDtos.HistoryResponse;
import com.manageros.core.followup.FollowUpDtos.RescheduleRequest;
import com.manageros.core.followup.FollowUpDtos.SnoozeRequest;
import com.manageros.core.followup.FollowUpDtos.StatusUpdateRequest;
import com.manageros.core.followup.FollowUpDtos.View;
import com.manageros.core.followup.FollowUpHistory.EventType;
import com.manageros.core.observation.ObservationService;
import com.manageros.core.strategy.StrategicIdeaService;
import com.manageros.core.team.TeamMember;
import com.manageros.core.team.TeamService;
import com.manageros.core.user.PreferencesService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FollowUpService {

    private static final Set<FollowUp.Status> OPEN_STATUSES =
            EnumSet.of(FollowUp.Status.OPEN, FollowUp.Status.IN_PROGRESS, FollowUp.Status.WAITING_FOR_RESPONSE);

    public record Filter(View view, UUID teamMemberId, FollowUp.Priority priority, FollowUp.Status status) {
    }

    private final FollowUpRepository repository;
    private final FollowUpHistoryRepository history;
    private final TeamService team;
    private final ObservationService observations;
    private final StrategicIdeaService ideas;
    private final TimeService time;
    private final PreferencesService preferences;
    private final IdempotencyService idempotency;
    private final AuditService audit;

    public FollowUpService(FollowUpRepository repository, FollowUpHistoryRepository history, TeamService team,
                           ObservationService observations, StrategicIdeaService ideas, TimeService time,
                           PreferencesService preferences, IdempotencyService idempotency, AuditService audit) {
        this.repository = repository;
        this.history = history;
        this.team = team;
        this.observations = observations;
        this.ideas = ideas;
        this.time = time;
        this.preferences = preferences;
        this.idempotency = idempotency;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PageResponse<FollowUpResponse> search(UUID ownerId, Filter f, int page, int size) {
        LocalDate today = today(ownerId);
        View view = f.view() == null ? View.ALL : f.view();
        List<FollowUp> source = switch (view) {
            case COMPLETED -> repository.findAllByOwnerIdAndStatusIn(ownerId, EnumSet.of(FollowUp.Status.COMPLETED, FollowUp.Status.CANCELLED));
            case ALL -> repository.findAllByOwnerId(ownerId);
            default -> repository.findAllByOwnerIdAndStatusIn(ownerId, OPEN_STATUSES);
        };
        List<FollowUp> filtered = source.stream()
                .filter(x -> matchesView(x, view, today))
                .filter(x -> f.teamMemberId() == null || f.teamMemberId().equals(x.getTeamMemberId()))
                .filter(x -> f.priority() == null || x.getPriority() == f.priority())
                .filter(x -> f.status() == null || x.getStatus() == f.status())
                .sorted(comparator(view))
                .toList();
        return PageResponse.ofList(toResponses(ownerId, filtered, today), page, size);
    }

    static boolean matchesView(FollowUp f, View view, LocalDate today) {
        return switch (view) {
            case ALL -> true;
            case OPEN -> !f.getStatus().isClosed();
            case TODAY -> !f.getStatus().isClosed() && today.equals(f.getDueDate());
            case OVERDUE -> f.isOverdue(today);
            case UPCOMING -> !f.getStatus().isClosed() && f.getDueDate() != null && f.getDueDate().isAfter(today);
            case CRITICAL -> !f.getStatus().isClosed() && f.getPriority() == FollowUp.Priority.CRITICAL;
            case WAITING -> f.getStatus() == FollowUp.Status.WAITING_FOR_RESPONSE;
            case COMPLETED -> f.getStatus().isClosed();
        };
    }

    private static Comparator<FollowUp> comparator(View view) {
        if (view == View.COMPLETED) {
            return Comparator.comparing(FollowUp::getCompletedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(FollowUp::getUpdatedAt, Comparator.reverseOrder());
        }
        return Comparator.comparing(FollowUp::getDueDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(f -> -f.getPriority().ordinal())
                .thenComparing(FollowUp::getCreatedAt);
    }

    @Transactional(readOnly = true)
    public FollowUpCounts counts(UUID ownerId) {
        LocalDate today = today(ownerId);
        List<FollowUp> open = repository.findAllByOwnerIdAndStatusIn(ownerId, OPEN_STATUSES);
        return new FollowUpCounts(
                (int) open.stream().filter(f -> matchesView(f, View.TODAY, today)).count(),
                (int) open.stream().filter(f -> matchesView(f, View.OVERDUE, today)).count(),
                (int) open.stream().filter(f -> matchesView(f, View.UPCOMING, today)).count(),
                (int) open.stream().filter(f -> matchesView(f, View.CRITICAL, today)).count(),
                (int) open.stream().filter(f -> matchesView(f, View.WAITING, today)).count(),
                open.size());
    }

    @Transactional(readOnly = true)
    public List<FollowUpResponse> openFollowUps(UUID ownerId) {
        LocalDate today = today(ownerId);
        List<FollowUp> open = repository.findAllByOwnerIdAndStatusIn(ownerId, OPEN_STATUSES).stream()
                .sorted(comparator(View.OPEN)).toList();
        return toResponses(ownerId, open, today);
    }

    @Transactional(readOnly = true)
    public List<FollowUpResponse> byIds(UUID ownerId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<FollowUp> found = repository.findAllByOwnerIdAndIdIn(ownerId, new HashSet<>(ids));
        if (found.size() != new HashSet<>(ids).size()) {
            throw NotFoundException.of("follow-up");
        }
        return toResponses(ownerId, found, today(ownerId));
    }

    @Transactional(readOnly = true)
    public FollowUpDetailResponse get(UUID ownerId, UUID id) {
        FollowUp f = require(ownerId, id);
        List<HistoryResponse> events = history.findAllByFollowUpIdAndOwnerIdOrderByCreatedAtAsc(id, ownerId).stream()
                .map(HistoryResponse::from).toList();
        return new FollowUpDetailResponse(toResponse(ownerId, f, today(ownerId)), events);
    }

    @Transactional
    public FollowUpResponse create(UUID ownerId, FollowUpRequest r, String idempotencyKey) {
        return idempotency.execute(ownerId, idempotencyKey, "follow-up.create", r, FollowUpResponse.class,
                () -> createInternal(ownerId, r));
    }

    @Transactional
    public FollowUpResponse createInternal(UUID ownerId, FollowUpRequest r) {
        validateReferences(ownerId, r);
        FollowUp f = new FollowUp(ownerId);
        apply(f, r);
        f.setOriginalDueDate(r.dueDate());
        repository.save(f);
        history.save(new FollowUpHistory(f, EventType.CREATED, null, null, null, time.now()));
        repository.flush();
        audit.record(ownerId, "FOLLOW_UP_CREATED", "FOLLOW_UP", f.getId());
        return toResponse(ownerId, f, today(ownerId));
    }

    @Transactional
    public FollowUpResponse update(UUID ownerId, UUID id, FollowUpRequest r) {
        FollowUp f = require(ownerId, id);
        ConflictException.checkVersion(r.version(), f.getVersion());
        validateReferences(ownerId, r);
        LocalDate previousDue = f.getDueDate();
        apply(f, r);
        if (f.getOriginalDueDate() == null) {
            f.setOriginalDueDate(r.dueDate());
        }
        boolean rescheduled = !Objects.equals(previousDue, f.getDueDate());
        history.save(new FollowUpHistory(f, rescheduled ? EventType.RESCHEDULED : EventType.UPDATED, f.getStatus(),
                previousDue, null, time.now()));
        repository.flush();
        return toResponse(ownerId, f, today(ownerId));
    }

    @Transactional
    public void delete(UUID ownerId, UUID id) {
        repository.delete(require(ownerId, id));
        audit.record(ownerId, "FOLLOW_UP_DELETED", "FOLLOW_UP", id);
    }

    @Transactional
    public FollowUpResponse complete(UUID ownerId, UUID id, CompleteRequest r) {
        FollowUp f = require(ownerId, id);
        ConflictException.checkVersion(r.version(), f.getVersion());
        if (f.getStatus() == FollowUp.Status.COMPLETED) {
            throw new ConflictException("already-completed", "Follow-up is already completed");
        }
        FollowUp.Status from = f.getStatus();
        f.setStatus(FollowUp.Status.COMPLETED);
        f.setCompletedAt(time.now());
        f.setCompletionNotes(blank(r.completionNotes()));
        history.save(new FollowUpHistory(f, EventType.COMPLETED, from, f.getDueDate(), blank(r.completionNotes()), time.now()));
        repository.flush();
        return toResponse(ownerId, f, today(ownerId));
    }

    @Transactional
    public FollowUpResponse reopen(UUID ownerId, UUID id, Long version) {
        FollowUp f = require(ownerId, id);
        ConflictException.checkVersion(version, f.getVersion());
        if (!f.getStatus().isClosed()) {
            throw new ConflictException("not-closed", "Only completed or cancelled follow-ups can be reopened");
        }
        FollowUp.Status from = f.getStatus();
        f.setStatus(FollowUp.Status.OPEN);
        f.setCompletedAt(null);
        history.save(new FollowUpHistory(f, EventType.REOPENED, from, f.getDueDate(), null, time.now()));
        repository.flush();
        return toResponse(ownerId, f, today(ownerId));
    }

    @Transactional
    public FollowUpResponse reschedule(UUID ownerId, UUID id, RescheduleRequest r) {
        FollowUp f = require(ownerId, id);
        ConflictException.checkVersion(r.version(), f.getVersion());
        if (f.getStatus().isClosed()) {
            throw new ConflictException("follow-up-closed", "Reopen the follow-up before rescheduling");
        }
        LocalDate previous = f.getDueDate();
        if (f.getOriginalDueDate() == null) {
            f.setOriginalDueDate(previous != null ? previous : r.dueDate());
        }
        f.setDueDate(r.dueDate());
        f.setReminderAt(r.reminderAt());
        history.save(new FollowUpHistory(f, EventType.RESCHEDULED, f.getStatus(), previous, blank(r.reason()), time.now()));
        repository.flush();
        return toResponse(ownerId, f, today(ownerId));
    }

    @Transactional
    public FollowUpResponse snooze(UUID ownerId, UUID id, SnoozeRequest r) {
        FollowUp f = require(ownerId, id);
        ConflictException.checkVersion(r.version(), f.getVersion());
        if (f.getStatus().isClosed()) {
            throw new ConflictException("follow-up-closed", "Closed follow-ups cannot be snoozed");
        }
        if (!r.until().isAfter(time.now())) {
            throw new BadRequestException("invalid-snooze", "Snooze time must be in the future");
        }
        f.setReminderAt(r.until());
        history.save(new FollowUpHistory(f, EventType.SNOOZED, f.getStatus(), f.getDueDate(), null, time.now()));
        repository.flush();
        return toResponse(ownerId, f, today(ownerId));
    }

    /**
     * Status transitions. Moving to WAITING_FOR_RESPONSE never completes the item: asking a question is not
     * the same as receiving the answer, so a new follow-up date can be supplied instead.
     */
    @Transactional
    public FollowUpResponse updateStatus(UUID ownerId, UUID id, StatusUpdateRequest r) {
        FollowUp f = require(ownerId, id);
        ConflictException.checkVersion(r.version(), f.getVersion());
        if (r.status() == FollowUp.Status.COMPLETED) {
            return complete(ownerId, id, new CompleteRequest(r.note(), r.version()));
        }
        FollowUp.Status from = f.getStatus();
        LocalDate previousDue = f.getDueDate();
        f.setStatus(r.status());
        if (from.isClosed() && !r.status().isClosed()) {
            f.setCompletedAt(null);
        }
        if (r.nextFollowUpDate() != null) {
            if (f.getOriginalDueDate() == null) {
                f.setOriginalDueDate(previousDue != null ? previousDue : r.nextFollowUpDate());
            }
            f.setDueDate(r.nextFollowUpDate());
        }
        if (r.reminderAt() != null) {
            f.setReminderAt(r.reminderAt());
        }
        history.save(new FollowUpHistory(f, EventType.STATUS_CHANGED, from, previousDue, blank(r.note()), time.now()));
        repository.flush();
        return toResponse(ownerId, f, today(ownerId));
    }

    @Transactional
    public HistoryResponse addNote(UUID ownerId, UUID id, String note) {
        FollowUp f = require(ownerId, id);
        FollowUpHistory h = history.save(new FollowUpHistory(f, EventType.NOTE_ADDED, f.getStatus(), f.getDueDate(),
                note.trim(), time.now()));
        f.touch();
        return HistoryResponse.from(h);
    }

    @Transactional(readOnly = true)
    public List<FollowUpHistory> historyBetween(UUID ownerId, Instant from, Instant to) {
        return history.findAllByOwnerIdAndCreatedAtBetweenOrderByCreatedAtAsc(ownerId, from, to);
    }

    @Transactional(readOnly = true)
    public FollowUp require(UUID ownerId, UUID id) {
        return repository.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("follow-up"));
    }

    private void validateReferences(UUID ownerId, FollowUpRequest r) {
        team.requireOwnedIfPresent(ownerId, r.teamMemberId());
        if (r.observationId() != null && !observations.exists(ownerId, r.observationId())) {
            throw NotFoundException.of("observation");
        }
        if (r.strategicIdeaId() != null && !ideas.exists(ownerId, r.strategicIdeaId())) {
            throw NotFoundException.of("strategic-idea");
        }
    }

    private static void apply(FollowUp f, FollowUpRequest r) {
        f.setTitle(r.title().trim());
        f.setDescription(blank(r.description()));
        f.setTeamMemberId(r.teamMemberId());
        f.setProjectReference(blank(r.projectReference()));
        f.setObservationId(r.observationId());
        f.setStrategicIdeaId(r.strategicIdeaId());
        f.setPriority(r.priority());
        f.setDueDate(r.dueDate());
        f.setReminderAt(r.reminderAt());
        f.setRecurrence(r.recurrence() == null ? FollowUp.Recurrence.NONE : r.recurrence());
        f.setRemindUntilCompleted(r.remindUntilCompleted());
    }

    private List<FollowUpResponse> toResponses(UUID ownerId, List<FollowUp> list, LocalDate today) {
        Set<UUID> memberIds = list.stream().map(FollowUp::getTeamMemberId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, TeamMember> members = team.byIds(ownerId, memberIds);
        return list.stream().map(f -> toResponse(f, members.get(f.getTeamMemberId()), today)).toList();
    }

    private FollowUpResponse toResponse(UUID ownerId, FollowUp f, LocalDate today) {
        TeamMember m = f.getTeamMemberId() == null ? null : team.byIds(ownerId, Set.of(f.getTeamMemberId())).get(f.getTeamMemberId());
        return toResponse(f, m, today);
    }

    private FollowUpResponse toResponse(FollowUp f, TeamMember m, LocalDate today) {
        boolean deadlineChanged = f.getOriginalDueDate() != null && !Objects.equals(f.getOriginalDueDate(), f.getDueDate());
        return new FollowUpResponse(f.getId(), f.getTitle(), f.getDescription(), f.getTeamMemberId(),
                m == null ? null : m.preferredName(), f.getProjectReference(), f.getObservationId(),
                f.getStrategicIdeaId(), f.getPriority(), f.getStatus(), f.getOriginalDueDate(), f.getDueDate(),
                f.getReminderAt(), f.getRecurrence(), f.isRemindUntilCompleted(), f.isOverdue(today), deadlineChanged,
                f.getCompletionNotes(), f.getCompletedAt(), f.getCreatedAt(), f.getUpdatedAt(),
                f.getVersion() == null ? 0 : f.getVersion());
    }

    private LocalDate today(UUID ownerId) {
        return time.today(preferences.zone(ownerId));
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
