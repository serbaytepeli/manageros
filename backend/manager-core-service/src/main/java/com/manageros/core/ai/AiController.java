package com.manageros.core.ai;

import com.manageros.core.common.security.CurrentUser;
import com.manageros.core.usage.AiUsageService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "AI")
public class AiController {

    public static final String REFINE_INSTRUCTIONS = "MORE_PROFESSIONAL|MORE_CONCISE|EXECUTIVE_ORIENTED|MORE_CONSTRUCTIVE"
            + "|REMOVE_DEFENSIVE|EMPHASIZE_BUSINESS_VALUE|EMPHASIZE_TEAM_CONTRIBUTION|CLARIFY_MANAGER_CONTRIBUTION"
            + "|REMOVE_EXAGGERATION|PRESENTATION_BULLETS|VERBAL_UPDATE|TRANSLATE_TR_EN|TRANSLATE_EN_TR|IMPROVE_CLARITY"
            + "|SUGGEST_ALTERNATIVES";

    public record RefineRequest(@NotBlank @Size(max = 12000) String text,
                                @NotBlank @Pattern(regexp = REFINE_INSTRUCTIONS) String instruction,
                                @Pattern(regexp = "tr|en") String language) {
    }

    /** The refined text is returned for comparison; nothing is overwritten automatically. */
    public record RefineResponse(String original, String refined, boolean simulated, String provider) {
    }

    private final AiGateway gateway;
    private final AiUsageService usage;
    private final CommunicationCoach coach;

    public AiController(AiGateway gateway, AiUsageService usage, CommunicationCoach coach) {
        this.gateway = gateway;
        this.usage = usage;
        this.coach = coach;
    }

    @GetMapping("/api/v1/ai/status")
    public AiGateway.AiStatus status() {
        return gateway.status(CurrentUser.id());
    }

    @PostMapping("/api/v1/ai/refine")
    public RefineResponse refine(@Valid @RequestBody RefineRequest request) {
        UUID ownerId = CurrentUser.id();
        return coach.refine(ownerId, request.text(), request.instruction(), request.language() == null ? "tr" : request.language());
    }

    @GetMapping("/api/v1/ai-usage")
    public AiUsageService.UsageSummary usage(@RequestParam(defaultValue = "30") int days) {
        return usage.summary(CurrentUser.id(), days, gateway.dailyLimit());
    }
}
