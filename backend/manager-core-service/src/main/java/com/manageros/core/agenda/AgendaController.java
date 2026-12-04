package com.manageros.core.agenda;

import com.manageros.core.agenda.AgendaDtos.AgendaItemRequest;
import com.manageros.core.agenda.AgendaDtos.AgendaItemResponse;
import com.manageros.core.agenda.AgendaDtos.CarryForwardRequest;
import com.manageros.core.agenda.AgendaDtos.CategoryRequest;
import com.manageros.core.agenda.AgendaDtos.CategoryResponse;
import com.manageros.core.agenda.AgendaDtos.CategoryUpdateRequest;
import com.manageros.core.agenda.AgendaDtos.ImportRequest;
import com.manageros.core.agenda.AgendaDtos.ReorderRequest;
import com.manageros.core.common.security.CurrentUser;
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
@RequestMapping("/api/v1/agenda")
@Tag(name = "Weekly agenda")
public class AgendaController {

    private final AgendaService service;

    public AgendaController(AgendaService service) {
        this.service = service;
    }

    @GetMapping("/categories")
    public List<CategoryResponse> categories() {
        return service.listCategories(CurrentUser.id());
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse createCategory(@Valid @RequestBody CategoryRequest request) {
        return service.createCategory(CurrentUser.id(), request);
    }

    @PutMapping("/categories/{id}")
    public CategoryResponse updateCategory(@PathVariable UUID id, @Valid @RequestBody CategoryUpdateRequest request) {
        return service.updateCategory(CurrentUser.id(), id, request);
    }

    @PostMapping("/categories/reorder")
    public List<CategoryResponse> reorder(@Valid @RequestBody ReorderRequest request) {
        return service.reorder(CurrentUser.id(), request.orderedIds());
    }

    @DeleteMapping("/categories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCategory(@PathVariable UUID id) {
        service.deleteCategory(CurrentUser.id(), id);
    }

    @GetMapping("/items")
    public List<AgendaItemResponse> items(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                          @RequestParam(required = false) UUID categoryId) {
        return service.listItems(CurrentUser.id(), from, to, categoryId);
    }

    @GetMapping("/items/{id}")
    public AgendaItemResponse get(@PathVariable UUID id) {
        return service.get(CurrentUser.id(), id);
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    public AgendaItemResponse create(@Valid @RequestBody AgendaItemRequest request,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.create(CurrentUser.id(), request, key);
    }

    @PutMapping("/items/{id}")
    public AgendaItemResponse update(@PathVariable UUID id, @Valid @RequestBody AgendaItemRequest request) {
        return service.update(CurrentUser.id(), id, request);
    }

    @DeleteMapping("/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }

    @GetMapping("/carry-forward-candidates")
    public List<AgendaItemResponse> candidates(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodStart) {
        return service.carryForwardCandidates(CurrentUser.id(), periodStart);
    }

    @PostMapping("/carry-forward")
    @ResponseStatus(HttpStatus.CREATED)
    public List<AgendaItemResponse> carryForward(@Valid @RequestBody CarryForwardRequest request) {
        return service.carryForward(CurrentUser.id(), request);
    }

    @PostMapping("/items/import")
    @ResponseStatus(HttpStatus.CREATED)
    public List<AgendaItemResponse> importRecords(@Valid @RequestBody ImportRequest request) {
        return service.importRecords(CurrentUser.id(), request);
    }
}
