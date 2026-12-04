package com.manageros.ai.api;

import com.manageros.ai.error.AiServiceException;
import com.manageros.ai.prompt.PromptLibrary;
import com.manageros.ai.provider.AiProvider;
import com.manageros.ai.provider.ReportBlueprints;
import com.manageros.ai.provider.SpeechProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Internal API called only by the core service (requests must carry a valid HMAC signature). */
@RestController
@RequestMapping("/internal/v1")
@Tag(name = "Internal AI API")
public class InternalController {

    private static final java.util.Set<String> REFINE_INSTRUCTIONS = java.util.Set.of("MORE_PROFESSIONAL", "MORE_CONCISE",
            "EXECUTIVE_ORIENTED", "MORE_CONSTRUCTIVE", "REMOVE_DEFENSIVE", "EMPHASIZE_BUSINESS_VALUE",
            "EMPHASIZE_TEAM_CONTRIBUTION", "CLARIFY_MANAGER_CONTRIBUTION", "REMOVE_EXAGGERATION", "PRESENTATION_BULLETS",
            "VERBAL_UPDATE", "TRANSLATE_TR_EN", "TRANSLATE_EN_TR", "IMPROVE_CLARITY", "SUGGEST_ALTERNATIVES");

    private final AiProvider provider;
    private final SpeechProvider speech;
    private final PromptLibrary prompts;

    public InternalController(AiProvider provider, SpeechProvider speech, PromptLibrary prompts) {
        this.provider = provider;
        this.speech = speech;
        this.prompts = prompts;
    }

    @GetMapping("/info")
    @Operation(summary = "Provider configuration (no secrets)")
    public Contracts.ProviderInfo info() {
        List<String> versions = new ArrayList<>(prompts.versions());
        if (provider.simulated()) {
            versions = List.of("deterministic@v1");
        }
        return new Contracts.ProviderInfo(provider.name(), provider.model(), provider.simulated(), provider.external(),
                provider.processingDestination(), speech.name(), speech.available(), speech.external(), speech.simulated(),
                versions);
    }

    @PostMapping("/capture/extract")
    @Operation(summary = "Extract record proposals from pseudonymised free text")
    public Contracts.CaptureResponse extract(@Valid @RequestBody Contracts.CaptureRequest request) {
        return provider.extract(request);
    }

    @PostMapping("/reports/generate")
    @Operation(summary = "Generate a report draft from pseudonymised context")
    public Contracts.ReportResponse generate(@Valid @RequestBody Contracts.ReportRequest request) {
        if (!ReportBlueprints.REPORT_TYPES.contains(request.reportType())) {
            throw new AiServiceException(HttpStatus.BAD_REQUEST, "unsupported-report-type", "Unsupported report type");
        }
        if (request.variant() != null) {
            boolean ok = switch (request.reportType()) {
                case "ACHIEVEMENT_NARRATIVE" -> ReportBlueprints.ACHIEVEMENT_FORMATS.contains(request.variant());
                case "STRATEGY_ANALYSIS" -> ReportBlueprints.STRATEGY_MODES.contains(request.variant());
                default -> false;
            };
            if (!ok) {
                throw new AiServiceException(HttpStatus.BAD_REQUEST, "invalid-variant", "Unsupported variant for this report type");
            }
        }
        if (!request.context().isObject()) {
            throw new AiServiceException(HttpStatus.BAD_REQUEST, "invalid-context", "Context must be a JSON object");
        }
        return provider.generate(request);
    }

    @PostMapping("/refine")
    @Operation(summary = "Rewrite text with the Communication Coach")
    public Contracts.RefineResponse refine(@Valid @RequestBody Contracts.RefineRequest request) {
        if (!REFINE_INSTRUCTIONS.contains(request.instruction())) {
            throw new AiServiceException(HttpStatus.BAD_REQUEST, "unsupported-instruction", "Unsupported refine instruction");
        }
        return provider.refine(request);
    }

    @PostMapping("/transcribe")
    @Operation(summary = "Transcribe a short voice note")
    public Contracts.TranscribeResponse transcribe(@Valid @RequestBody Contracts.TranscribeRequest request) {
        return speech.transcribe(request);
    }
}
