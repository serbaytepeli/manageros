package com.manageros.core.observation;

import com.manageros.core.common.api.PageResponse;
import com.manageros.core.common.security.CurrentUser;
import com.manageros.core.observation.ObservationDtos.CoverageResponse;
import com.manageros.core.observation.ObservationDtos.ObservationRequest;
import com.manageros.core.observation.ObservationDtos.ObservationResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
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
@RequestMapping("/api/v1/observations")
@Tag(name = "Observations")
public class ObservationController {

    private final ObservationService service;

    public ObservationController(ObservationService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<ObservationResponse> search(
            @RequestParam(required = false) UUID teamMemberId,
            @RequestParam(required = false) Observation.Sentiment sentiment,
            @RequestParam(required = false) UUID competencyId,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return service.search(CurrentUser.id(),
                new ObservationService.Filter(teamMemberId, sentiment, competencyId, year, month, from, to, q), page, size);
    }

    @GetMapping("/{id}")
    public ObservationResponse get(@PathVariable UUID id) {
        return service.get(CurrentUser.id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ObservationResponse create(@Valid @RequestBody ObservationRequest request,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.create(CurrentUser.id(), request, key);
    }

    @PutMapping("/{id}")
    public ObservationResponse update(@PathVariable UUID id, @Valid @RequestBody ObservationRequest request) {
        return service.update(CurrentUser.id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }

    @GetMapping("/coverage/{teamMemberId}")
    public CoverageResponse coverage(@PathVariable UUID teamMemberId,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.coverage(CurrentUser.id(), teamMemberId, from, to);
    }
}
