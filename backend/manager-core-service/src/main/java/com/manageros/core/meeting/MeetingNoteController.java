package com.manageros.core.meeting;

import com.manageros.core.common.security.CurrentUser;
import com.manageros.core.meeting.MeetingDtos.MeetingNoteRequest;
import com.manageros.core.meeting.MeetingDtos.MeetingNoteResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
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
@RequestMapping("/api/v1/meeting-notes")
@Tag(name = "Meeting notes")
public class MeetingNoteController {

    private final MeetingNoteService service;

    public MeetingNoteController(MeetingNoteService service) {
        this.service = service;
    }

    @GetMapping
    public List<MeetingNoteResponse> list(@RequestParam(required = false) UUID teamMemberId,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.list(CurrentUser.id(), teamMemberId, from, to);
    }

    @GetMapping("/{id}")
    public MeetingNoteResponse get(@PathVariable UUID id) {
        return service.get(CurrentUser.id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MeetingNoteResponse create(@Valid @RequestBody MeetingNoteRequest request,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.create(CurrentUser.id(), request, key);
    }

    @PutMapping("/{id}")
    public MeetingNoteResponse update(@PathVariable UUID id, @Valid @RequestBody MeetingNoteRequest request) {
        return service.update(CurrentUser.id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }
}
