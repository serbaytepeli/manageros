package com.manageros.core.strategy;

import com.manageros.core.achievement.AchievementDtos.AchievementRequest;
import com.manageros.core.achievement.AchievementDtos.AchievementResponse;
import com.manageros.core.achievement.AchievementService;
import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.idempotency.IdempotencyService;
import com.manageros.core.strategy.StrategyDtos.ConvertToAchievementRequest;
import com.manageros.core.strategy.StrategyDtos.StrategicIdeaRequest;
import com.manageros.core.strategy.StrategyDtos.StrategicIdeaResponse;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StrategicIdeaService {

    private final StrategicIdeaRepository repository;
    private final AchievementService achievements;
    private final IdempotencyService idempotency;
    private final AuditService audit;

    public StrategicIdeaService(StrategicIdeaRepository repository, AchievementService achievements,
                                IdempotencyService idempotency, AuditService audit) {
        this.repository = repository;
        this.achievements = achievements;
        this.idempotency = idempotency;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<StrategicIdeaResponse> list(UUID ownerId, StrategicIdea.Status status, String tag, boolean includeArchived) {
        return repository.findAllByOwnerIdOrderByUpdatedAtDesc(ownerId).stream()
                .filter(i -> status != null ? i.getStatus() == status
                        : includeArchived || i.getStatus() != StrategicIdea.Status.ARCHIVED)
                .filter(i -> tag == null || i.getTags().contains(tag.toLowerCase(Locale.ROOT)))
                .map(StrategicIdeaResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public StrategicIdeaResponse get(UUID ownerId, UUID id) {
        return StrategicIdeaResponse.from(require(ownerId, id));
    }

    @Transactional(readOnly = true)
    public boolean exists(UUID ownerId, UUID id) {
        return repository.existsByIdAndOwnerId(id, ownerId);
    }

    @Transactional(readOnly = true)
    public List<StrategicIdea> byIds(UUID ownerId, Collection<UUID> ids) {
        Set<UUID> unique = new HashSet<>(ids);
        List<StrategicIdea> found = repository.findAllByOwnerIdAndIdIn(ownerId, unique);
        if (found.size() != unique.size()) {
            throw NotFoundException.of("strategic-idea");
        }
        return found;
    }

    @Transactional
    public StrategicIdeaResponse create(UUID ownerId, StrategicIdeaRequest r, String idempotencyKey) {
        return idempotency.execute(ownerId, idempotencyKey, "strategic-idea.create", r, StrategicIdeaResponse.class,
                () -> createInternal(ownerId, r));
    }

    @Transactional
    public StrategicIdeaResponse createInternal(UUID ownerId, StrategicIdeaRequest r) {
        StrategicIdea idea = new StrategicIdea(ownerId);
        apply(ownerId, idea, r);
        repository.save(idea);
        repository.flush();
        audit.record(ownerId, "STRATEGIC_IDEA_CREATED", "STRATEGIC_IDEA", idea.getId());
        return StrategicIdeaResponse.from(idea);
    }

    @Transactional
    public StrategicIdeaResponse update(UUID ownerId, UUID id, StrategicIdeaRequest r) {
        StrategicIdea idea = require(ownerId, id);
        ConflictException.checkVersion(r.version(), idea.getVersion());
        apply(ownerId, idea, r);
        repository.flush();
        return StrategicIdeaResponse.from(idea);
    }

    @Transactional
    public StrategicIdeaResponse setStatus(UUID ownerId, UUID id, StrategicIdea.Status status) {
        StrategicIdea idea = require(ownerId, id);
        idea.setStatus(status);
        repository.flush();
        return StrategicIdeaResponse.from(idea);
    }

    @Transactional
    public void delete(UUID ownerId, UUID id) {
        repository.delete(require(ownerId, id));
        audit.record(ownerId, "STRATEGIC_IDEA_DELETED", "STRATEGIC_IDEA", id);
    }

    /**
     * Converts an implemented idea into an achievement record. Proposed benefits are kept as context only;
     * the achievement result contains only what the manager states actually happened.
     */
    @Transactional
    public AchievementResponse convertToAchievement(UUID ownerId, UUID id, ConvertToAchievementRequest r) {
        StrategicIdea idea = require(ownerId, id);
        if (idea.getStatus() != StrategicIdea.Status.IMPLEMENTED) {
            throw new ConflictException("idea-not-implemented", "Only implemented ideas can be converted into achievements");
        }
        AchievementRequest request = new AchievementRequest(idea.getTitle(), idea.getDescription(), r.achievedOn(),
                idea.getProjectReference(), idea.getCurrentProblem(), null, null, null, null,
                r.actualResult() == null || r.actualResult().isBlank() ? null : r.actualResult().trim(),
                null, Set.of(), List.of(), Set.of(), false, null);
        AchievementResponse created = achievements.createInternal(ownerId, request, idea.getId());
        idea.getAchievementIds().add(created.id());
        idea.touch();
        repository.flush();
        return created;
    }

    private StrategicIdea require(UUID ownerId, UUID id) {
        return repository.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("strategic-idea"));
    }

    private void apply(UUID ownerId, StrategicIdea i, StrategicIdeaRequest r) {
        Set<UUID> achievementIds = r.achievementIds() == null ? Set.of() : new HashSet<>(r.achievementIds());
        if (!achievementIds.isEmpty()) {
            achievements.byIds(ownerId, achievementIds);
        }
        i.setTitle(r.title().trim());
        i.setDescription(r.description().trim());
        i.setCurrentProblem(blank(r.currentProblem()));
        i.setCurrentState(blank(r.currentState()));
        i.setDesiredState(blank(r.desiredState()));
        i.setProjectReference(blank(r.projectReference()));
        i.setStrategicObjective(blank(r.strategicObjective()));
        i.setTimeHorizon(r.timeHorizon());
        i.setTargetAudience(r.targetAudience());
        if (r.status() != null) {
            i.setStatus(r.status());
        }
        i.setExpectedBenefits(blank(r.expectedBenefits()));
        i.setDependencies(blank(r.dependencies()));
        i.setRisks(blank(r.risks()));
        i.setIncludeInReport(r.includeInReport());
        i.replaceTags(r.tags() == null ? Set.of() : r.tags().stream()
                .map(t -> t.trim().toLowerCase(Locale.ROOT)).filter(t -> !t.isEmpty()).collect(Collectors.toSet()));
        i.replaceAchievements(achievementIds);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
