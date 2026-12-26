package com.manageros.core.ai.chatgpt;

import com.manageros.core.ai.AiGateway;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in manager's own ChatGPT plan connection. Every operation is scoped to {@link CurrentUser}: there is
 * no way to read, use or change another account's connection.
 */
@RestController
@RequestMapping("/api/v1/ai/chatgpt")
@Tag(name = "ChatGPT plan")
public class ChatGptController {

    public record ConnectRequest(Boolean newAccount) {
    }

    public record ModelRequest(@NotBlank @Size(max = 120) String model) {
    }

    private final ChatGptConnectionService service;
    private final AiGateway gateway;

    public ChatGptController(ChatGptConnectionService service, AiGateway gateway) {
        this.service = service;
        this.gateway = gateway;
    }

    @GetMapping
    @Operation(summary = "ChatGPT plan connection status (no tokens)")
    public ChatGptConnectionService.Status status() {
        return service.status(CurrentUser.id(), gateway.chatGptSubscriptionActive());
    }

    @PostMapping("/connect")
    @Operation(summary = "Start Sign in with ChatGPT; open the returned URL in a browser on the ManagerOS computer")
    public ChatGptConnectionService.ConnectStart connect(@RequestBody(required = false) ConnectRequest request) {
        UUID ownerId = CurrentUser.id();
        requireProvider();
        return service.start(ownerId, request != null && Boolean.TRUE.equals(request.newAccount()));
    }

    @PostMapping("/recheck")
    @Operation(summary = "Check the connected account again (model list and eligibility) and return the status")
    public ChatGptConnectionService.Status recheck() {
        requireProvider();
        return service.recheck(CurrentUser.id(), true);
    }

    @GetMapping("/models")
    @Operation(summary = "Models available to the connected ChatGPT account")
    public ChatGptConnectionService.Models models() {
        requireProvider();
        return service.models(CurrentUser.id());
    }

    @PutMapping("/model")
    @Operation(summary = "Select the ChatGPT model used for this account's AI features")
    public ChatGptConnectionService.Models selectModel(@Valid @RequestBody ModelRequest request) {
        requireProvider();
        return service.selectModel(CurrentUser.id(), request.model());
    }

    @DeleteMapping("/connection")
    @Operation(summary = "Disconnect: revoke the refresh token and erase the tokens")
    public ChatGptConnectionService.Disconnected disconnect(@RequestParam(defaultValue = "false") boolean forgetAccount) {
        return service.disconnect(CurrentUser.id(), forgetAccount);
    }

    private void requireProvider() {
        if (!gateway.chatGptSubscriptionActive()) {
            throw new ConflictException("chatgpt-provider-disabled",
                    "The ChatGPT plan provider is not enabled on this server (MANAGEROS_AI_PROVIDER=chatgpt_subscription)");
        }
    }
}
