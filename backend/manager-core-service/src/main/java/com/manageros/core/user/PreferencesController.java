package com.manageros.core.user;

import com.manageros.core.common.security.CurrentUser;
import com.manageros.core.user.PreferencesDtos.ExternalAiConsentRequest;
import com.manageros.core.user.PreferencesDtos.PreferencesResponse;
import com.manageros.core.user.PreferencesDtos.UpdatePreferencesRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/preferences")
@Tag(name = "Preferences")
public class PreferencesController {

    private final PreferencesService service;

    public PreferencesController(PreferencesService service) {
        this.service = service;
    }

    @GetMapping
    public PreferencesResponse get() {
        return service.get(CurrentUser.id());
    }

    @PutMapping
    public PreferencesResponse update(@Valid @RequestBody UpdatePreferencesRequest request) {
        return service.update(CurrentUser.id(), request);
    }

    @PostMapping("/external-ai-consent")
    public PreferencesResponse consent(@RequestBody ExternalAiConsentRequest request) {
        return service.setExternalAiConsent(CurrentUser.id(), request.granted());
    }
}
