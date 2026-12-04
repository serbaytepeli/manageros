package com.manageros.core.achievement;

import com.manageros.core.achievement.AchievementDtos.AchievementRequest;
import com.manageros.core.achievement.AchievementDtos.AchievementResponse;
import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.idempotency.IdempotencyService;
import com.manageros.core.team.TeamService;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AchievementService {

    private final AchievementRepository repository;
    private final TeamService team;
    private final IdempotencyService idempotency;
    private final AuditService audit;

    public AchievementService(AchievementRepository repository, TeamService team, IdempotencyService idempotency,
                              AuditService audit) {
        this.repository = repository;
        this.team = team;
        this.idempotency = idempotency;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<AchievementResponse> list(UUID ownerId, LocalDate from, LocalDate to, Achievement.ImpactCategory category,
                                          UUID teamMemberId) {
        return repository.findAllByOwnerIdOrderByAchievedOnDescCreatedAtDesc(ownerId).stream()
                .filter(a -> from == null || !a.getAchievedOn().isBefore(from))
                .filter(a -> to == null || !a.getAchievedOn().isAfter(to))
                .filter(a -> category == null || a.getImpactCategories().contains(category))
                .filter(a -> teamMemberId == null || a.getTeamMemberIds().contains(teamMemberId))
                .map(AchievementResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<AchievementResponse> recent(UUID ownerId, int limit) {
        return repository.findAllByOwnerIdOrderByAchievedOnDescCreatedAtDesc(ownerId, PageRequest.of(0, limit)).stream()
                .map(AchievementResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public AchievementResponse get(UUID ownerId, UUID id) {
        return AchievementResponse.from(require(ownerId, id));
    }

    @Transactional(readOnly = true)
    public List<Achievement> byIds(UUID ownerId, Collection<UUID> ids) {
        Set<UUID> unique = new HashSet<>(ids);
        List<Achievement> found = repository.findAllByOwnerIdAndIdIn(ownerId, unique);
        if (found.size() != unique.size()) {
            throw NotFoundException.of("achievement");
        }
        return found;
    }

    @Transactional(readOnly = true)
    public List<Achievement> between(UUID ownerId, LocalDate from, LocalDate to) {
        return repository.findAllByOwnerIdAndAchievedOnBetweenOrderByAchievedOnAsc(ownerId, from, to);
    }

    @Transactional(readOnly = true)
    public boolean exists(UUID ownerId, UUID id) {
        return repository.existsByIdAndOwnerId(id, ownerId);
    }

    @Transactional
    public AchievementResponse create(UUID ownerId, AchievementRequest r, String idempotencyKey) {
        return idempotency.execute(ownerId, idempotencyKey, "achievement.create", r, AchievementResponse.class,
                () -> createInternal(ownerId, r, null));
    }

    @Transactional
    public AchievementResponse createInternal(UUID ownerId, AchievementRequest r, UUID sourceIdeaId) {
        Achievement a = new Achievement(ownerId);
        apply(ownerId, a, r);
        a.setSourceStrategicIdeaId(sourceIdeaId);
        repository.save(a);
        repository.flush();
        audit.record(ownerId, "ACHIEVEMENT_CREATED", "ACHIEVEMENT", a.getId());
        return AchievementResponse.from(a);
    }

    @Transactional
    public AchievementResponse update(UUID ownerId, UUID id, AchievementRequest r) {
        Achievement a = require(ownerId, id);
        ConflictException.checkVersion(r.version(), a.getVersion());
        apply(ownerId, a, r);
        repository.flush();
        return AchievementResponse.from(a);
    }

    @Transactional
    public void delete(UUID ownerId, UUID id) {
        repository.delete(require(ownerId, id));
        audit.record(ownerId, "ACHIEVEMENT_DELETED", "ACHIEVEMENT", id);
    }

    public Achievement require(UUID ownerId, UUID id) {
        return repository.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("achievement"));
    }

    private void apply(UUID ownerId, Achievement a, AchievementRequest r) {
        Set<UUID> members = r.teamMemberIds() == null ? Set.of() : new HashSet<>(r.teamMemberIds());
        if (team.byIds(ownerId, members).size() != members.size()) {
            throw NotFoundException.of("team-member");
        }
        a.setTitle(r.title().trim());
        a.setDescription(r.description().trim());
        a.setAchievedOn(r.achievedOn());
        a.setProjectReference(blank(r.projectReference()));
        a.setProblem(blank(r.problem()));
        a.setChallenges(blank(r.challenges()));
        a.setActions(blank(r.actions()));
        a.setTeamContribution(blank(r.teamContribution()));
        a.setManagerContribution(blank(r.managerContribution()));
        a.setResult(blank(r.result()));
        a.setEvidence(blank(r.evidence()));
        a.setIncludeInReport(r.includeInReport());
        a.replaceCollections(r.impactCategories() == null ? Set.of() : r.impactCategories(),
                r.metrics() == null ? List.of() : r.metrics().stream()
                        .map(m -> new Achievement.Metric(m.name().trim(), m.value().trim(), blank(m.unit()))).toList(),
                members);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
