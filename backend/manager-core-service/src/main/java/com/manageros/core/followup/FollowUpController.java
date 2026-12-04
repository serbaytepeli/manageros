package com.manageros.core.followup;

import com.manageros.core.common.api.PageResponse;
import com.manageros.core.common.security.CurrentUser;
import com.manageros.core.followup.FollowUpDtos.CompleteRequest;
import com.manageros.core.followup.FollowUpDtos.FollowUpCounts;
import com.manageros.core.followup.FollowUpDtos.FollowUpDetailResponse;
import com.manageros.core.followup.FollowUpDtos.FollowUpRequest;
import com.manageros.core.followup.FollowUpDtos.FollowUpResponse;
import com.manageros.core.followup.FollowUpDtos.HistoryResponse;
import com.manageros.core.followup.FollowUpDtos.NoteRequest;
import com.manageros.core.followup.FollowUpDtos.RescheduleRequest;
import com.manageros.core.followup.FollowUpDtos.SnoozeRequest;
import com.manageros.core.followup.FollowUpDtos.StatusUpdateRequest;
import com.manageros.core.followup.FollowUpDtos.View;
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
@RequestMapping("/api/v1/follow-ups")
@Tag(name = "Follow-ups")
public class FollowUpController {

    private final FollowUpService service;

    public FollowUpController(FollowUpService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<FollowUpResponse> search(@RequestParam(defaultValue = "ALL") View view,
                                                 @RequestParam(required = false) UUID teamMemberId,
                                                 @RequestParam(required = false) FollowUp.Priority priority,
                                                 @RequestParam(required = false) FollowUp.Status status,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "50") int size) {
        return service.search(CurrentUser.id(), new FollowUpService.Filter(view, teamMemberId, priority, status), page, size);
    }

    @GetMapping("/counts")
    public FollowUpCounts counts() {
        return service.counts(CurrentUser.id());
    }

    /** All open follow-ups, used by the mobile client to reconcile locally scheduled reminders. */
    @GetMapping("/open")
    public List<FollowUpResponse> open() {
        return service.openFollowUps(CurrentUser.id());
    }

    @GetMapping("/{id}")
    public FollowUpDetailResponse get(@PathVariable UUID id) {
        return service.get(CurrentUser.id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FollowUpResponse create(@Valid @RequestBody FollowUpRequest request,
                                   @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.create(CurrentUser.id(), request, key);
    }

    @PutMapping("/{id}")
    public FollowUpResponse update(@PathVariable UUID id, @Valid @RequestBody FollowUpRequest request) {
        return service.update(CurrentUser.id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }

    @PostMapping("/{id}/complete")
    public FollowUpResponse complete(@PathVariable UUID id, @Valid @RequestBody CompleteRequest request) {
        return service.complete(CurrentUser.id(), id, request);
    }

    @PostMapping("/{id}/reopen")
    public FollowUpResponse reopen(@PathVariable UUID id, @RequestParam(required = false) Long version) {
        return service.reopen(CurrentUser.id(), id, version);
    }

    @PostMapping("/{id}/reschedule")
    public FollowUpResponse reschedule(@PathVariable UUID id, @Valid @RequestBody RescheduleRequest request) {
        return service.reschedule(CurrentUser.id(), id, request);
    }

    @PostMapping("/{id}/snooze")
    public FollowUpResponse snooze(@PathVariable UUID id, @Valid @RequestBody SnoozeRequest request) {
        return service.snooze(CurrentUser.id(), id, request);
    }

    @PostMapping("/{id}/status")
    public FollowUpResponse status(@PathVariable UUID id, @Valid @RequestBody StatusUpdateRequest request) {
        return service.updateStatus(CurrentUser.id(), id, request);
    }

    @PostMapping("/{id}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    public HistoryResponse note(@PathVariable UUID id, @Valid @RequestBody NoteRequest request) {
        return service.addNote(CurrentUser.id(), id, request.note());
    }
}
