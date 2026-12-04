package com.manageros.core.agenda;

import com.manageros.core.achievement.Achievement;
import com.manageros.core.achievement.AchievementService;
import com.manageros.core.agenda.AgendaDtos.AgendaItemRequest;
import com.manageros.core.agenda.AgendaDtos.AgendaItemResponse;
import com.manageros.core.agenda.AgendaDtos.CategoryRequest;
import com.manageros.core.agenda.AgendaDtos.CategoryResponse;
import com.manageros.core.agenda.AgendaDtos.CategoryUpdateRequest;
import com.manageros.core.agenda.AgendaDtos.CarryForwardRequest;
import com.manageros.core.agenda.AgendaDtos.ImportRequest;
import com.manageros.core.auth.UserRegisteredEvent;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.idempotency.IdempotencyService;
import com.manageros.core.common.time.TimeService;
import com.manageros.core.followup.FollowUp;
import com.manageros.core.followup.FollowUpService;
import com.manageros.core.strategy.StrategicIdea;
import com.manageros.core.strategy.StrategicIdeaService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AgendaService {

    /** The manager's original four-category structure is enabled by default; extras are opt-in. */
    public static final List<String> DEFAULT_ENABLED = List.of("CRITICAL_TOPICS", "PROBLEMS_INCIDENTS", "PROJECT_STATUS", "OTHER_TOPICS");
    public static final List<String> DEFAULT_OPTIONAL = List.of("ACHIEVEMENTS", "RISKS_DEPENDENCIES", "DECISIONS_SUPPORT", "NEXT_WEEK_PRIORITIES");
    static final int STALE_DAYS = 14;

    private final AgendaCategoryRepository categories;
    private final AgendaItemRepository items;
    private final FollowUpService followUps;
    private final AchievementService achievements;
    private final StrategicIdeaService ideas;
    private final IdempotencyService idempotency;
    private final TimeService time;

    public AgendaService(AgendaCategoryRepository categories, AgendaItemRepository items, FollowUpService followUps,
                         AchievementService achievements, StrategicIdeaService ideas, IdempotencyService idempotency,
                         TimeService time) {
        this.categories = categories;
        this.items = items;
        this.followUps = followUps;
        this.achievements = achievements;
        this.ideas = ideas;
        this.idempotency = idempotency;
        this.time = time;
    }

    @EventListener
    public void onUserRegistered(UserRegisteredEvent event) {
        int order = 0;
        for (String code : DEFAULT_ENABLED) {
            categories.save(new AgendaCategory(event.userId(), code, null, order++ * 10, true));
        }
        for (String code : DEFAULT_OPTIONAL) {
            categories.save(new AgendaCategory(event.userId(), code, null, order++ * 10, false));
        }
    }

    // ----- categories -----

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories(UUID ownerId) {
        return categories.findAllByOwnerIdOrderBySortOrderAsc(ownerId).stream().map(CategoryResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<AgendaCategory> categoryEntities(UUID ownerId) {
        return categories.findAllByOwnerIdOrderBySortOrderAsc(ownerId);
    }

    @Transactional
    public CategoryResponse createCategory(UUID ownerId, CategoryRequest r) {
        int order = r.sortOrder() != null ? r.sortOrder() : categories.findAllByOwnerIdOrderBySortOrderAsc(ownerId).stream()
                .mapToInt(AgendaCategory::getSortOrder).max().orElse(0) + 10;
        AgendaCategory c = categories.save(new AgendaCategory(ownerId, null, r.name().trim(), order,
                r.enabled() == null || r.enabled()));
        categories.flush();
        return CategoryResponse.from(c);
    }

    @Transactional
    public CategoryResponse updateCategory(UUID ownerId, UUID id, CategoryUpdateRequest r) {
        AgendaCategory c = requireCategory(ownerId, id);
        ConflictException.checkVersion(r.version(), c.getVersion());
        if (r.name() != null) {
            c.setName(r.name().isBlank() ? null : r.name().trim());
            if (c.getName() == null && c.getCode() == null) {
                throw new BadRequestException("category-name-required", "Custom categories require a name");
            }
        }
        if (r.sortOrder() != null) {
            c.setSortOrder(r.sortOrder());
        }
        if (r.enabled() != null) {
            c.setEnabled(r.enabled());
        }
        categories.flush();
        return CategoryResponse.from(c);
    }

    @Transactional
    public List<CategoryResponse> reorder(UUID ownerId, List<UUID> orderedIds) {
        List<AgendaCategory> all = categories.findAllByOwnerIdOrderBySortOrderAsc(ownerId);
        Set<UUID> known = all.stream().map(AgendaCategory::getId).collect(Collectors.toSet());
        if (!known.containsAll(orderedIds) || new HashSet<>(orderedIds).size() != orderedIds.size()) {
            throw new BadRequestException("invalid-order", "Order must reference each category at most once");
        }
        int order = 0;
        for (UUID id : orderedIds) {
            int o = order++ * 10;
            all.stream().filter(c -> c.getId().equals(id)).findFirst().ifPresent(c -> c.setSortOrder(o));
        }
        for (AgendaCategory c : all) {
            if (!orderedIds.contains(c.getId())) {
                c.setSortOrder(order++ * 10);
            }
        }
        categories.flush();
        return listCategories(ownerId);
    }

    @Transactional
    public void deleteCategory(UUID ownerId, UUID id) {
        AgendaCategory c = requireCategory(ownerId, id);
        if (c.getCode() != null) {
            throw new ConflictException("builtin-category", "Built-in categories can be disabled but not deleted");
        }
        if (items.existsByOwnerIdAndCategoryId(ownerId, id)) {
            throw new ConflictException("category-in-use", "Move or delete the category's items first");
        }
        categories.delete(c);
    }

    // ----- items -----

    @Transactional(readOnly = true)
    public List<AgendaItemResponse> listItems(UUID ownerId, LocalDate from, LocalDate to, UUID categoryId) {
        if (from.isAfter(to)) {
            throw new BadRequestException("invalid-date-range", "Start date must not be after end date");
        }
        Instant now = time.now();
        return items.findAllByOwnerIdAndRelevantDateBetweenOrderByRelevantDateAsc(ownerId, from, to).stream()
                .filter(i -> categoryId == null || i.getCategoryId().equals(categoryId))
                .map(i -> toResponse(i, now)).toList();
    }

    @Transactional(readOnly = true)
    public List<AgendaItem> itemsBetween(UUID ownerId, LocalDate from, LocalDate to) {
        return items.findAllByOwnerIdAndRelevantDateBetweenOrderByRelevantDateAsc(ownerId, from, to);
    }

    @Transactional(readOnly = true)
    public long countBetween(UUID ownerId, LocalDate from, LocalDate to) {
        return items.countByOwnerIdAndRelevantDateBetween(ownerId, from, to);
    }

    @Transactional(readOnly = true)
    public AgendaItemResponse get(UUID ownerId, UUID id) {
        return toResponse(requireItem(ownerId, id), time.now());
    }

    @Transactional
    public AgendaItemResponse create(UUID ownerId, AgendaItemRequest r, String idempotencyKey) {
        return idempotency.execute(ownerId, idempotencyKey, "agenda-item.create", r, AgendaItemResponse.class,
                () -> createInternal(ownerId, r));
    }

    @Transactional
    public AgendaItemResponse createInternal(UUID ownerId, AgendaItemRequest r) {
        validate(ownerId, r);
        AgendaItem i = new AgendaItem(ownerId);
        apply(i, r);
        items.save(i);
        items.flush();
        return toResponse(i, time.now());
    }

    @Transactional
    public AgendaItemResponse update(UUID ownerId, UUID id, AgendaItemRequest r) {
        AgendaItem i = requireItem(ownerId, id);
        ConflictException.checkVersion(r.version(), i.getVersion());
        validate(ownerId, r);
        apply(i, r);
        items.flush();
        return toResponse(i, time.now());
    }

    @Transactional
    public void delete(UUID ownerId, UUID id) {
        items.delete(requireItem(ownerId, id));
    }

    /** Unresolved items from before the period start that have not been carried forward yet. */
    @Transactional(readOnly = true)
    public List<AgendaItemResponse> carryForwardCandidates(UUID ownerId, LocalDate periodStart) {
        List<AgendaItem> unresolved = items.findAllByOwnerIdAndRelevantDateBeforeAndStatusNot(ownerId, periodStart,
                AgendaItem.ProjectStatus.COMPLETED);
        if (unresolved.isEmpty()) {
            return List.of();
        }
        Set<UUID> alreadyCarried = items.findAllByOwnerIdAndCarriedFromIdIn(ownerId,
                        unresolved.stream().map(AgendaItem::getId).toList()).stream()
                .map(AgendaItem::getCarriedFromId).collect(Collectors.toSet());
        Instant now = time.now();
        return unresolved.stream().filter(i -> !alreadyCarried.contains(i.getId()))
                .sorted((a, b) -> b.getRelevantDate().compareTo(a.getRelevantDate()))
                .map(i -> toResponse(i, now)).toList();
    }

    @Transactional
    public List<AgendaItemResponse> carryForward(UUID ownerId, CarryForwardRequest r) {
        List<AgendaItem> sources = items.findAllByOwnerIdAndIdIn(ownerId, new HashSet<>(r.itemIds()));
        if (sources.size() != new HashSet<>(r.itemIds()).size()) {
            throw NotFoundException.of("agenda-item");
        }
        Set<UUID> alreadyCarried = items.findAllByOwnerIdAndCarriedFromIdIn(ownerId, r.itemIds()).stream()
                .map(AgendaItem::getCarriedFromId).collect(Collectors.toSet());
        List<AgendaItemResponse> created = new ArrayList<>();
        Instant now = time.now();
        for (AgendaItem src : sources) {
            if (src.isResolved()) {
                throw new ConflictException("item-resolved", "Completed items are not carried forward");
            }
            if (alreadyCarried.contains(src.getId())) {
                continue;
            }
            AgendaItem copy = new AgendaItem(ownerId);
            copy.setCategoryId(src.getCategoryId());
            copy.setTitle(src.getTitle());
            copy.setDescription(src.getDescription());
            copy.setPriority(src.getPriority());
            copy.setProjectReference(src.getProjectReference());
            copy.setStatus(src.getStatus());
            copy.setRelevantDate(r.targetDate());
            copy.setBusinessImpact(src.getBusinessImpact());
            copy.setNextAction(src.getNextAction());
            copy.setTargetDate(src.getTargetDate());
            copy.setIncludeInReport(src.isIncludeInReport());
            copy.setFollowUpId(src.getFollowUpId());
            copy.setAchievementId(src.getAchievementId());
            copy.setStrategicIdeaId(src.getStrategicIdeaId());
            copy.setCarriedFromId(src.getId());
            items.save(copy);
            created.add(toResponse(copy, now));
        }
        items.flush();
        return created;
    }

    /** Creates agenda items from existing records so the manager never re-types the same information. */
    @Transactional
    public List<AgendaItemResponse> importRecords(UUID ownerId, ImportRequest r) {
        List<AgendaCategory> cats = categories.findAllByOwnerIdOrderBySortOrderAsc(ownerId);
        List<AgendaItemResponse> created = new ArrayList<>();
        if (r.followUpIds() != null && !r.followUpIds().isEmpty()) {
            for (var f : followUps.byIds(ownerId, r.followUpIds())) {
                UUID cat = categoryFor(cats, f.priority() == FollowUp.Priority.CRITICAL ? "CRITICAL_TOPICS" : "OTHER_TOPICS");
                created.add(createInternal(ownerId, new AgendaItemRequest(cat, f.title(), f.description(), f.priority(),
                        f.projectReference(), f.status() == FollowUp.Status.COMPLETED ? AgendaItem.ProjectStatus.COMPLETED
                        : AgendaItem.ProjectStatus.IN_PROGRESS, r.relevantDate(), null, null, f.dueDate(), true, f.id(),
                        null, null, null)));
            }
        }
        if (r.achievementIds() != null && !r.achievementIds().isEmpty()) {
            for (Achievement a : achievements.byIds(ownerId, r.achievementIds())) {
                UUID cat = categoryFor(cats, enabledCode(cats, "ACHIEVEMENTS") ? "ACHIEVEMENTS" : "PROJECT_STATUS");
                created.add(createInternal(ownerId, new AgendaItemRequest(cat, a.getTitle(), a.getDescription(),
                        FollowUp.Priority.NORMAL, a.getProjectReference(), AgendaItem.ProjectStatus.COMPLETED,
                        r.relevantDate(), a.getResult(), null, null, true, null, a.getId(), null, null)));
            }
        }
        if (r.strategicIdeaIds() != null && !r.strategicIdeaIds().isEmpty()) {
            for (StrategicIdea idea : ideas.byIds(ownerId, r.strategicIdeaIds())) {
                UUID cat = categoryFor(cats, "OTHER_TOPICS");
                created.add(createInternal(ownerId, new AgendaItemRequest(cat, idea.getTitle(), idea.getDescription(),
                        FollowUp.Priority.NORMAL, idea.getProjectReference(), AgendaItem.ProjectStatus.NOT_STARTED,
                        r.relevantDate(), null, null, null, true, null, null, idea.getId(), null)));
            }
        }
        return created;
    }

    private static boolean enabledCode(List<AgendaCategory> cats, String code) {
        return cats.stream().anyMatch(c -> code.equals(c.getCode()) && c.isEnabled());
    }

    private static UUID categoryFor(List<AgendaCategory> cats, String code) {
        return cats.stream().filter(c -> code.equals(c.getCode())).findFirst()
                .or(() -> cats.stream().filter(AgendaCategory::isEnabled).findFirst())
                .map(AgendaCategory::getId)
                .orElseThrow(() -> new ConflictException("no-agenda-category", "No agenda category available"));
    }

    private void validate(UUID ownerId, AgendaItemRequest r) {
        requireCategory(ownerId, r.categoryId());
        if (r.followUpId() != null) {
            followUps.require(ownerId, r.followUpId());
        }
        if (r.achievementId() != null && !achievements.exists(ownerId, r.achievementId())) {
            throw NotFoundException.of("achievement");
        }
        if (r.strategicIdeaId() != null && !ideas.exists(ownerId, r.strategicIdeaId())) {
            throw NotFoundException.of("strategic-idea");
        }
    }

    private static void apply(AgendaItem i, AgendaItemRequest r) {
        i.setCategoryId(r.categoryId());
        i.setTitle(r.title().trim());
        i.setDescription(blank(r.description()));
        i.setPriority(r.priority());
        i.setProjectReference(blank(r.projectReference()));
        i.setStatus(r.status());
        i.setRelevantDate(r.relevantDate());
        i.setBusinessImpact(blank(r.businessImpact()));
        i.setNextAction(blank(r.nextAction()));
        i.setTargetDate(r.targetDate());
        i.setIncludeInReport(r.includeInReport());
        i.setFollowUpId(r.followUpId());
        i.setAchievementId(r.achievementId());
        i.setStrategicIdeaId(r.strategicIdeaId());
    }

    static AgendaItemResponse toResponse(AgendaItem i, Instant now) {
        boolean stale = !i.isResolved() && i.getUpdatedAt() != null
                && ChronoUnit.DAYS.between(i.getUpdatedAt(), now) >= STALE_DAYS;
        return new AgendaItemResponse(i.getId(), i.getCategoryId(), i.getTitle(), i.getDescription(), i.getPriority(),
                i.getProjectReference(), i.getStatus(), i.getRelevantDate(), i.getBusinessImpact(), i.getNextAction(),
                i.getTargetDate(), i.isIncludeInReport(), i.getFollowUpId(), i.getAchievementId(), i.getStrategicIdeaId(),
                i.getCarriedFromId(), stale, i.getCreatedAt(), i.getUpdatedAt(), i.getVersion() == null ? 0 : i.getVersion());
    }

    private AgendaCategory requireCategory(UUID ownerId, UUID id) {
        return categories.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("agenda-category"));
    }

    private AgendaItem requireItem(UUID ownerId, UUID id) {
        return items.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("agenda-item"));
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
