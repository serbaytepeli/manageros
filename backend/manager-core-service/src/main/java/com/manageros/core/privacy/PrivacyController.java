package com.manageros.core.privacy;

import com.manageros.core.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/privacy")
@Tag(name = "Privacy")
public class PrivacyController {

    public record ConfirmedPasswordRequest(@NotBlank @Size(max = 128) String password,
                                           @NotBlank @Pattern(regexp = "DELETE") String confirmation) {
    }

    private final PrivacyService service;

    public PrivacyController(PrivacyService service) {
        this.service = service;
    }

    @GetMapping("/export")
    public Map<String, Object> export() {
        return service.export(CurrentUser.id());
    }

    @PostMapping("/erase-content")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void erase(@Valid @RequestBody ConfirmedPasswordRequest request) {
        service.eraseAllContent(CurrentUser.id(), request.password());
    }

    @PostMapping("/delete-account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(@Valid @RequestBody ConfirmedPasswordRequest request) {
        service.deleteAccount(CurrentUser.id(), request.password());
    }
}
