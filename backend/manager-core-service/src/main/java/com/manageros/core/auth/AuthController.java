package com.manageros.core.auth;

import com.manageros.core.auth.AuthDtos.ChangePasswordRequest;
import com.manageros.core.auth.AuthDtos.LoginRequest;
import com.manageros.core.auth.AuthDtos.RefreshRequest;
import com.manageros.core.auth.AuthDtos.RegisterRequest;
import com.manageros.core.auth.AuthDtos.SessionResponse;
import com.manageros.core.auth.AuthDtos.TokenResponse;
import com.manageros.core.common.security.AuthenticatedUser;
import com.manageros.core.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public TokenResponse register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        return authService.register(request, http.getRemoteAddr());
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return authService.login(request, http.getRemoteAddr());
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout() {
        AuthenticatedUser user = CurrentUser.get();
        authService.logout(user.userId(), user.sessionId());
    }

    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll() {
        authService.logoutAll(CurrentUser.id());
    }

    @GetMapping("/sessions")
    public List<SessionResponse> sessions() {
        AuthenticatedUser user = CurrentUser.get();
        return authService.listSessions(user.userId(), user.sessionId());
    }

    @DeleteMapping("/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeSession(@PathVariable UUID id) {
        authService.revokeSession(CurrentUser.id(), id);
    }

    @PostMapping("/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        AuthenticatedUser user = CurrentUser.get();
        authService.changePassword(user.userId(), user.sessionId(), request);
    }
}
