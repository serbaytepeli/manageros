package com.manageros.core.competency;

import com.manageros.core.common.security.CurrentUser;
import com.manageros.core.competency.CompetencyDtos.CompetencyRequest;
import com.manageros.core.competency.CompetencyDtos.CompetencyResponse;
import com.manageros.core.team.TeamMember;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/competencies")
@Tag(name = "Competencies")
public class CompetencyController {

    private final CompetencyService service;

    public CompetencyController(CompetencyService service) {
        this.service = service;
    }

    @GetMapping
    public List<CompetencyResponse> list(@RequestParam(defaultValue = "false") boolean includeArchived,
                                         @RequestParam(required = false) TeamMember.Role role) {
        return service.list(CurrentUser.id(), includeArchived, role);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CompetencyResponse create(@Valid @RequestBody CompetencyRequest request) {
        return service.create(CurrentUser.id(), request);
    }

    @PutMapping("/{id}")
    public CompetencyResponse update(@PathVariable UUID id, @Valid @RequestBody CompetencyRequest request) {
        return service.update(CurrentUser.id(), id, request);
    }

    @PostMapping("/{id}/archive")
    public CompetencyResponse archive(@PathVariable UUID id) {
        return service.setArchived(CurrentUser.id(), id, true);
    }

    @PostMapping("/{id}/restore")
    public CompetencyResponse restore(@PathVariable UUID id) {
        return service.setArchived(CurrentUser.id(), id, false);
    }
}
