package com.manageros.core.capture;

import com.manageros.core.capture.CaptureDtos.AnalyzeRequest;
import com.manageros.core.capture.CaptureDtos.ConfirmRequest;
import com.manageros.core.capture.CaptureDtos.ConfirmResponse;
import com.manageros.core.capture.CaptureDtos.DraftResponse;
import com.manageros.core.capture.CaptureDtos.TranscriptionResponse;
import com.manageros.core.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/smart-capture")
@Tag(name = "Smart Capture")
public class CaptureController {

    private final CaptureService service;

    public CaptureController(CaptureService service) {
        this.service = service;
    }

    @PostMapping("/analyze")
    @ResponseStatus(HttpStatus.CREATED)
    public DraftResponse analyze(@Valid @RequestBody AnalyzeRequest request,
                                 @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.analyze(CurrentUser.id(), request, key);
    }

    @GetMapping("/drafts/{id}")
    public DraftResponse get(@PathVariable UUID id) {
        return service.get(CurrentUser.id(), id);
    }

    @PostMapping("/drafts/{id}/confirm")
    public ConfirmResponse confirm(@PathVariable UUID id, @Valid @RequestBody ConfirmRequest request,
                                   @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.confirm(CurrentUser.id(), id, request, key);
    }

    @PostMapping("/drafts/{id}/discard")
    public DraftResponse discard(@PathVariable UUID id) {
        return service.discard(CurrentUser.id(), id);
    }

    @PostMapping(value = "/transcriptions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TranscriptionResponse transcribe(@RequestPart("audio") MultipartFile audio,
                                            @RequestParam(required = false) String language) {
        return service.transcribe(CurrentUser.id(), audio, language);
    }
}
