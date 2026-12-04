package com.manageros.core.strategy;

import com.manageros.core.achievement.AchievementDtos.AchievementResponse;
import com.manageros.core.common.security.CurrentUser;
import com.manageros.core.strategy.StrategyDtos.ConvertToAchievementRequest;
import com.manageros.core.strategy.StrategyDtos.StrategicIdeaRequest;
import com.manageros.core.strategy.StrategyDtos.StrategicIdeaResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/strategic-ideas")
@Tag(name = "Strategic ideas")
public class StrategicIdeaController {

    private final StrategicIdeaService service;

    public StrategicIdeaController(StrategicIdeaService service) {
        this.service = service;
    }

    @GetMapping
    public List<StrategicIdeaResponse> list(@RequestParam(required = false) StrategicIdea.Status status,
                                            @RequestParam(required = false) String tag,
                                            @RequestParam(defaultValue = "false") boolean includeArchived) {
        return service.list(CurrentUser.id(), status, tag, includeArchived);
    }

    @GetMapping("/{id}")
    public StrategicIdeaResponse get(@PathVariable UUID id) {
        return service.get(CurrentUser.id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StrategicIdeaResponse create(@Valid @RequestBody StrategicIdeaRequest request,
                                        @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.create(CurrentUser.id(), request, key);
    }

    @PutMapping("/{id}")
    public StrategicIdeaResponse update(@PathVariable UUID id, @Valid @RequestBody StrategicIdeaRequest request) {
        return service.update(CurrentUser.id(), id, request);
    }

    @PostMapping("/{id}/archive")
    public StrategicIdeaResponse archive(@PathVariable UUID id) {
        return service.setStatus(CurrentUser.id(), id, StrategicIdea.Status.ARCHIVED);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }

    @PostMapping("/{id}/convert-to-achievement")
    @ResponseStatus(HttpStatus.CREATED)
    public AchievementResponse convert(@PathVariable UUID id, @Valid @RequestBody ConvertToAchievementRequest request) {
        return service.convertToAchievement(CurrentUser.id(), id, request);
    }
}
