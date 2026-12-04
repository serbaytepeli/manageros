package com.manageros.core.team;

import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.idempotency.IdempotencyService;
import com.manageros.core.common.time.TimeService;
import com.manageros.core.team.TeamDtos.RoleHistoryResponse;
import com.manageros.core.team.TeamDtos.TeamMemberDetailResponse;
import com.manageros.core.team.TeamDtos.TeamMemberRequest;
import com.manageros.core.team.TeamDtos.TeamMemberResponse;
import com.manageros.core.user.PreferencesService;
import java.text.Collator;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeamService {

    private static final Locale TR = Locale.forLanguageTag("tr-TR");

    private final TeamMemberRepository members;
    private final RoleHistoryRepository roleHistory;
    private final TimeService time;
    private final PreferencesService preferences;
    private final AuditService audit;
    private final IdempotencyService idempotency;

    public TeamService(TeamMemberRepository members, RoleHistoryRepository roleHistory, TimeService time,
                       PreferencesService preferences, AuditService audit, IdempotencyService idempotency) {
        this.members = members;
        this.roleHistory = roleHistory;
        this.time = time;
        this.preferences = preferences;
        this.audit = audit;
        this.idempotency = idempotency;
    }

    @Transactional(readOnly = true)
    public List<TeamMemberResponse> list(UUID ownerId, TeamMember.Status status, TeamMember.Role role,
                                         TeamMember.Seniority seniority, String query) {
        String q = query == null ? null : query.trim().toLowerCase(TR);
        Collator collator = Collator.getInstance(TR);
        return members.findAllByOwnerId(ownerId).stream()
                .filter(m -> status == null || m.getStatus() == status)
                .filter(m -> role == null || m.getRole() == role)
                .filter(m -> seniority == null || m.getSeniority() == seniority)
                .filter(m -> q == null || q.isEmpty() || matches(m, q))
                .sorted(Comparator.comparing(TeamMember::getFirstName, collator).thenComparing(TeamMember::getLastName, collator))
                .map(TeamMemberResponse::from)
                .toList();
    }

    private static boolean matches(TeamMember m, String q) {
        return (m.fullName() + " " + (m.getDisplayName() == null ? "" : m.getDisplayName()) + " "
                + (m.getCustomTitle() == null ? "" : m.getCustomTitle())).toLowerCase(TR).contains(q);
    }

    @Transactional(readOnly = true)
    public TeamMemberDetailResponse get(UUID ownerId, UUID id) {
        TeamMember m = require(ownerId, id);
        List<RoleHistoryResponse> history = roleHistory
                .findAllByTeamMemberIdAndOwnerIdOrderByEffectiveFromDescCreatedAtDesc(id, ownerId).stream()
                .map(h -> new RoleHistoryResponse(h.getRole(), h.getSeniority(), h.getCustomTitle(),
                        h.getEffectiveFrom(), h.getCreatedAt()))
                .toList();
        return new TeamMemberDetailResponse(TeamMemberResponse.from(m), history);
    }

    @Transactional
    public TeamMemberResponse create(UUID ownerId, TeamMemberRequest r, String idempotencyKey) {
        return idempotency.execute(ownerId, idempotencyKey, "team-member.create", r, TeamMemberResponse.class, () -> {
            TeamMember m = new TeamMember(ownerId);
            apply(m, r);
            members.save(m);
            LocalDate effective = r.roleEffectiveFrom() != null ? r.roleEffectiveFrom()
                    : r.joinedOn() != null ? r.joinedOn() : time.today(preferences.zone(ownerId));
            roleHistory.save(new RoleHistoryEntry(m, effective, time.now()));
            audit.record(ownerId, "TEAM_MEMBER_CREATED", "TEAM_MEMBER", m.getId());
            members.flush();
            return TeamMemberResponse.from(m);
        });
    }

    @Transactional
    public TeamMemberResponse update(UUID ownerId, UUID id, TeamMemberRequest r) {
        TeamMember m = require(ownerId, id);
        ConflictException.checkVersion(r.version(), m.getVersion());
        boolean roleChanged = m.getRole() != r.role() || m.getSeniority() != r.seniority()
                || !java.util.Objects.equals(m.getCustomTitle(), blankToNull(r.customTitle()));
        apply(m, r);
        if (roleChanged) {
            LocalDate effective = r.roleEffectiveFrom() != null ? r.roleEffectiveFrom() : time.today(preferences.zone(ownerId));
            roleHistory.save(new RoleHistoryEntry(m, effective, time.now()));
        }
        members.flush();
        return TeamMemberResponse.from(m);
    }

    @Transactional
    public TeamMemberResponse archive(UUID ownerId, UUID id, LocalDate leftOn) {
        TeamMember m = require(ownerId, id);
        if (m.getStatus() == TeamMember.Status.ARCHIVED) {
            throw new ConflictException("already-archived", "Team member is already archived");
        }
        LocalDate left = leftOn != null ? leftOn : time.today(preferences.zone(ownerId));
        if (m.getJoinedOn() != null && left.isBefore(m.getJoinedOn())) {
            throw new BadRequestException("invalid-left-date", "Departure date cannot precede the joining date");
        }
        m.archive(time.now(), left);
        audit.record(ownerId, "TEAM_MEMBER_ARCHIVED", "TEAM_MEMBER", m.getId());
        members.flush();
        return TeamMemberResponse.from(m);
    }

    @Transactional
    public TeamMemberResponse restore(UUID ownerId, UUID id) {
        TeamMember m = require(ownerId, id);
        if (m.getStatus() == TeamMember.Status.ACTIVE) {
            throw new ConflictException("not-archived", "Team member is not archived");
        }
        m.restore();
        audit.record(ownerId, "TEAM_MEMBER_RESTORED", "TEAM_MEMBER", m.getId());
        members.flush();
        return TeamMemberResponse.from(m);
    }

    @Transactional(readOnly = true)
    public TeamMember require(UUID ownerId, UUID id) {
        return members.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("team-member"));
    }

    /** Validates that an optional reference belongs to the caller. */
    @Transactional(readOnly = true)
    public void requireOwnedIfPresent(UUID ownerId, UUID id) {
        if (id != null && !members.existsByIdAndOwnerId(id, ownerId)) {
            throw NotFoundException.of("team-member");
        }
    }

    @Transactional(readOnly = true)
    public Map<UUID, TeamMember> byIds(UUID ownerId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return new java.util.HashMap<>(); // mutable: callers look up nullable member ids
        }
        return members.findAllByOwnerIdAndIdIn(ownerId, ids).stream()
                .collect(Collectors.toMap(TeamMember::getId, Function.identity()));
    }

    @Transactional(readOnly = true)
    public List<TeamMember> all(UUID ownerId) {
        return members.findAllByOwnerId(ownerId);
    }

    @Transactional(readOnly = true)
    public List<TeamMember> active(UUID ownerId) {
        return members.findAllByOwnerIdAndStatus(ownerId, TeamMember.Status.ACTIVE);
    }

    @Transactional(readOnly = true)
    public long activeCount(UUID ownerId) {
        return members.countByOwnerIdAndStatus(ownerId, TeamMember.Status.ACTIVE);
    }

    private static void apply(TeamMember m, TeamMemberRequest r) {
        if (r.joinedOn() != null && m.getLeftOn() != null && m.getLeftOn().isBefore(r.joinedOn())) {
            throw new BadRequestException("invalid-joined-date", "Joining date cannot follow the departure date");
        }
        m.setFirstName(r.firstName().trim());
        m.setLastName(r.lastName().trim());
        m.setDisplayName(blankToNull(r.displayName()));
        m.setRole(r.role());
        m.setSeniority(r.seniority());
        m.setCustomTitle(blankToNull(r.customTitle()));
        m.setJoinedOn(r.joinedOn());
        m.setProfileNotes(blankToNull(r.profileNotes()));
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
