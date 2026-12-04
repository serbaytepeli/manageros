package com.manageros.core.meeting;

import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.idempotency.IdempotencyService;
import com.manageros.core.meeting.MeetingDtos.MeetingNoteRequest;
import com.manageros.core.meeting.MeetingDtos.MeetingNoteResponse;
import com.manageros.core.report.ReportLookup;
import com.manageros.core.team.TeamMember;
import com.manageros.core.team.TeamService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MeetingNoteService {

    private final MeetingNoteRepository repository;
    private final TeamService team;
    private final ReportLookup reports;
    private final IdempotencyService idempotency;
    private final AuditService audit;

    public MeetingNoteService(MeetingNoteRepository repository, TeamService team, ReportLookup reports,
                              IdempotencyService idempotency, AuditService audit) {
        this.repository = repository;
        this.team = team;
        this.reports = reports;
        this.idempotency = idempotency;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<MeetingNoteResponse> list(UUID ownerId, UUID teamMemberId, LocalDate from, LocalDate to) {
        List<MeetingNote> notes = repository.findAllByOwnerIdOrderByMeetingDateDescCreatedAtDesc(ownerId).stream()
                .filter(n -> teamMemberId == null || teamMemberId.equals(n.getTeamMemberId()))
                .filter(n -> from == null || !n.getMeetingDate().isBefore(from))
                .filter(n -> to == null || !n.getMeetingDate().isAfter(to))
                .toList();
        Map<UUID, TeamMember> members = team.byIds(ownerId, notes.stream().map(MeetingNote::getTeamMemberId)
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        return notes.stream().map(n -> MeetingNoteResponse.from(n, name(members.get(n.getTeamMemberId())))).toList();
    }

    @Transactional(readOnly = true)
    public List<MeetingNote> entities(UUID ownerId, UUID teamMemberId, LocalDate from, LocalDate to) {
        return repository.findAllByOwnerIdOrderByMeetingDateDescCreatedAtDesc(ownerId).stream()
                .filter(n -> teamMemberId.equals(n.getTeamMemberId()))
                .filter(n -> !n.getMeetingDate().isBefore(from) && !n.getMeetingDate().isAfter(to))
                .toList();
    }

    @Transactional(readOnly = true)
    public MeetingNoteResponse get(UUID ownerId, UUID id) {
        MeetingNote n = require(ownerId, id);
        return MeetingNoteResponse.from(n, n.getTeamMemberId() == null ? null
                : team.require(ownerId, n.getTeamMemberId()).preferredName());
    }

    @Transactional
    public MeetingNoteResponse create(UUID ownerId, MeetingNoteRequest r, String idempotencyKey) {
        return idempotency.execute(ownerId, idempotencyKey, "meeting-note.create", r, MeetingNoteResponse.class,
                () -> createInternal(ownerId, r, MeetingNote.Source.MANUAL));
    }

    @Transactional
    public MeetingNoteResponse createInternal(UUID ownerId, MeetingNoteRequest r, MeetingNote.Source source) {
        validate(ownerId, r);
        MeetingNote n = new MeetingNote(ownerId, source);
        apply(n, r);
        repository.save(n);
        repository.flush();
        audit.record(ownerId, "MEETING_NOTE_CREATED", "MEETING_NOTE", n.getId());
        return MeetingNoteResponse.from(n, n.getTeamMemberId() == null ? null
                : team.require(ownerId, n.getTeamMemberId()).preferredName());
    }

    @Transactional
    public MeetingNoteResponse update(UUID ownerId, UUID id, MeetingNoteRequest r) {
        MeetingNote n = require(ownerId, id);
        ConflictException.checkVersion(r.version(), n.getVersion());
        validate(ownerId, r);
        apply(n, r);
        repository.flush();
        return MeetingNoteResponse.from(n, n.getTeamMemberId() == null ? null
                : team.require(ownerId, n.getTeamMemberId()).preferredName());
    }

    @Transactional
    public void delete(UUID ownerId, UUID id) {
        repository.delete(require(ownerId, id));
        audit.record(ownerId, "MEETING_NOTE_DELETED", "MEETING_NOTE", id);
    }

    private void validate(UUID ownerId, MeetingNoteRequest r) {
        team.requireOwnedIfPresent(ownerId, r.teamMemberId());
        if (r.reportId() != null && !reports.exists(ownerId, r.reportId())) {
            throw NotFoundException.of("report");
        }
    }

    private MeetingNote require(UUID ownerId, UUID id) {
        return repository.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("meeting-note"));
    }

    private static void apply(MeetingNote n, MeetingNoteRequest r) {
        n.setTeamMemberId(r.teamMemberId());
        n.setReportId(r.reportId());
        n.setMeetingDate(r.meetingDate());
        n.setTitle(r.title().trim());
        n.setNotes(blank(r.notes()));
        n.setEmployeeFeedback(blank(r.employeeFeedback()));
        n.setManagerCommitments(blank(r.managerCommitments()));
        n.setAgreedActions(blank(r.agreedActions()));
    }

    private static String name(TeamMember m) {
        return m == null ? null : m.preferredName();
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
