package com.manageros.core.report;

import com.manageros.core.common.security.CurrentUser;
import com.manageros.core.report.ReportDtos.ExportResponse;
import com.manageros.core.report.ReportDtos.GenerateReportRequest;
import com.manageros.core.report.ReportDtos.ManualReportRequest;
import com.manageros.core.report.ReportDtos.RefineReportRequest;
import com.manageros.core.report.ReportDtos.RefineReportResponse;
import com.manageros.core.report.ReportDtos.ReportResponse;
import com.manageros.core.report.ReportDtos.ReportSummary;
import com.manageros.core.report.ReportDtos.UpdateContentRequest;
import com.manageros.core.report.ReportDtos.VersionResponse;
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
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping
    public List<ReportSummary> list(@RequestParam(required = false) ReportType type,
                                    @RequestParam(required = false) UUID teamMemberId,
                                    @RequestParam(required = false) UUID strategicIdeaId,
                                    @RequestParam(required = false) UUID achievementId,
                                    @RequestParam(required = false) Report.Status status,
                                    @RequestParam(defaultValue = "false") boolean includeArchived) {
        return service.list(CurrentUser.id(), type, teamMemberId, strategicIdeaId, achievementId, status, includeArchived);
    }

    @GetMapping("/{id}")
    public ReportResponse get(@PathVariable UUID id) {
        return service.get(CurrentUser.id(), id);
    }

    @GetMapping("/{id}/versions/{number}")
    public VersionResponse version(@PathVariable UUID id, @PathVariable int number) {
        return service.version(CurrentUser.id(), id, number);
    }

    @PostMapping("/generate")
    @ResponseStatus(HttpStatus.CREATED)
    public ReportResponse generate(@Valid @RequestBody GenerateReportRequest request,
                                   @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.generate(CurrentUser.id(), request, key);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReportResponse createManual(@Valid @RequestBody ManualReportRequest request) {
        return service.createManual(CurrentUser.id(), request);
    }

    @PostMapping("/{id}/regenerate")
    public ReportResponse regenerate(@PathVariable UUID id) {
        return service.regenerate(CurrentUser.id(), id);
    }

    @PutMapping("/{id}/content")
    public ReportResponse updateContent(@PathVariable UUID id, @Valid @RequestBody UpdateContentRequest request) {
        return service.updateContent(CurrentUser.id(), id, request);
    }

    @PostMapping("/{id}/review")
    public ReportResponse review(@PathVariable UUID id) {
        return service.markReviewed(CurrentUser.id(), id);
    }

    @PostMapping("/{id}/archive")
    public ReportResponse archive(@PathVariable UUID id) {
        return service.archive(CurrentUser.id(), id);
    }

    @PostMapping("/{id}/refine")
    public RefineReportResponse refine(@PathVariable UUID id, @Valid @RequestBody RefineReportRequest request) {
        return service.refine(CurrentUser.id(), id, request.instruction(), request.text());
    }

    @GetMapping("/{id}/export")
    public ExportResponse export(@PathVariable UUID id, @RequestParam(defaultValue = "markdown") String format) {
        return service.export(CurrentUser.id(), id, format);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }
}
