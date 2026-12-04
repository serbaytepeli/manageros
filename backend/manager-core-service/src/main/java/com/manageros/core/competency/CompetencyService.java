package com.manageros.core.competency;

import com.manageros.core.auth.UserRegisteredEvent;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.competency.CompetencyDtos.CompetencyRequest;
import com.manageros.core.competency.CompetencyDtos.CompetencyResponse;
import com.manageros.core.team.TeamMember;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CompetencyService {

    private final CompetencyRepository repository;

    public CompetencyService(CompetencyRepository repository) {
        this.repository = repository;
    }

    @EventListener
    public void onUserRegistered(UserRegisteredEvent event) {
        int order = 0;
        for (DefaultCompetencies.Definition d : DefaultCompetencies.all()) {
            repository.save(new Competency(event.userId(), d.code(), null, d.role(), order++ * 10));
        }
    }

    @Transactional(readOnly = true)
    public List<CompetencyResponse> list(UUID ownerId, boolean includeArchived, TeamMember.Role role) {
        return repository.findAllByOwnerIdOrderBySortOrderAsc(ownerId).stream()
                .filter(c -> includeArchived || !c.isArchived())
                .filter(c -> role == null || c.appliesTo(role))
                .map(CompetencyResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Competency> entities(UUID ownerId) {
        return repository.findAllByOwnerIdOrderBySortOrderAsc(ownerId);
    }

    @Transactional
    public CompetencyResponse create(UUID ownerId, CompetencyRequest r) {
        int order = r.sortOrder() != null ? r.sortOrder()
                : repository.findAllByOwnerIdOrderBySortOrderAsc(ownerId).stream().mapToInt(Competency::getSortOrder).max().orElse(0) + 10;
        Competency c = repository.save(new Competency(ownerId, null, r.name().trim(), r.applicableRole(), order));
        repository.flush();
        return CompetencyResponse.from(c);
    }

    @Transactional
    public CompetencyResponse update(UUID ownerId, UUID id, CompetencyRequest r) {
        Competency c = require(ownerId, id);
        ConflictException.checkVersion(r.version(), c.getVersion());
        c.setName(r.name().trim());
        c.setApplicableRole(r.applicableRole());
        if (r.sortOrder() != null) {
            c.setSortOrder(r.sortOrder());
        }
        repository.flush();
        return CompetencyResponse.from(c);
    }

    @Transactional
    public CompetencyResponse setArchived(UUID ownerId, UUID id, boolean archived) {
        Competency c = require(ownerId, id);
        c.setArchived(archived);
        repository.flush();
        return CompetencyResponse.from(c);
    }

    /**
     * Resolves competency ids for an observation and verifies ownership. Archived competencies stay valid
     * for existing observations but cannot be newly assigned unless already present.
     */
    @Transactional(readOnly = true)
    public Set<UUID> validateForAssignment(UUID ownerId, Collection<UUID> ids, TeamMember.Role role, Set<UUID> alreadyAssigned) {
        if (ids == null || ids.isEmpty()) {
            return new HashSet<>();
        }
        Set<UUID> unique = new HashSet<>(ids);
        List<Competency> found = repository.findAllByOwnerIdAndIdIn(ownerId, unique);
        if (found.size() != unique.size()) {
            throw new NotFoundException("competency-not-found", "One or more competencies were not found");
        }
        for (Competency c : found) {
            if (c.isArchived() && !alreadyAssigned.contains(c.getId())) {
                throw new BadRequestException("competency-archived", "Archived competencies cannot be assigned");
            }
            if (!c.appliesTo(role)) {
                throw new BadRequestException("competency-role-mismatch", "Competency does not apply to the team member's role");
            }
        }
        return unique;
    }

    private Competency require(UUID ownerId, UUID id) {
        return repository.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("competency"));
    }
}
