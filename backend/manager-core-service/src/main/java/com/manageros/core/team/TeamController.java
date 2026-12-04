package com.manageros.core.team;

import com.manageros.core.common.security.CurrentUser;
import com.manageros.core.privacy.PrivacyService;
import com.manageros.core.team.TeamDtos.ArchiveRequest;
import com.manageros.core.team.TeamDtos.PermanentDeleteRequest;
import com.manageros.core.team.TeamDtos.TeamMemberDetailResponse;
import com.manageros.core.team.TeamDtos.TeamMemberRequest;
import com.manageros.core.team.TeamDtos.TeamMemberResponse;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/team-members")
@Tag(name = "Team")
public class TeamController {

    private final TeamService service;
    private final PrivacyService privacy;

    public TeamController(TeamService service, PrivacyService privacy) {
        this.service = service;
        this.privacy = privacy;
    }

    @GetMapping
    public List<TeamMemberResponse> list(@RequestParam(required = false) TeamMember.Status status,
                                         @RequestParam(required = false) TeamMember.Role role,
                                         @RequestParam(required = false) TeamMember.Seniority seniority,
                                         @RequestParam(required = false) String q) {
        return service.list(CurrentUser.id(), status, role, seniority, q);
    }

    @GetMapping("/{id}")
    public TeamMemberDetailResponse get(@PathVariable UUID id) {
        return service.get(CurrentUser.id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TeamMemberResponse create(@Valid @RequestBody TeamMemberRequest request,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.create(CurrentUser.id(), request, key);
    }

    @PutMapping("/{id}")
    public TeamMemberResponse update(@PathVariable UUID id, @Valid @RequestBody TeamMemberRequest request) {
        return service.update(CurrentUser.id(), id, request);
    }

    @PostMapping("/{id}/archive")
    public TeamMemberResponse archive(@PathVariable UUID id, @RequestBody(required = false) ArchiveRequest request) {
        return service.archive(CurrentUser.id(), id, request == null ? null : request.leftOn());
    }

    @PostMapping("/{id}/restore")
    public TeamMemberResponse restore(@PathVariable UUID id) {
        return service.restore(CurrentUser.id(), id);
    }

    /** Permanent deletion requires typing the member's full name as explicit confirmation. */
    @PostMapping("/{id}/permanent-delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void permanentDelete(@PathVariable UUID id, @Valid @RequestBody PermanentDeleteRequest request) {
        privacy.deleteMemberPermanently(CurrentUser.id(), id, request.confirmName());
    }
}
