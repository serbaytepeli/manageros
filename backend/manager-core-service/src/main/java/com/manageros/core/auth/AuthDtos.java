package com.manageros.core.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 320) String email,
            @NotBlank @Size(min = 10, max = 128) String password,
            @NotBlank @Size(max = 120) String displayName,
            @Pattern(regexp = "tr|en") String language,
            @Size(max = 64) String timeZone,
            @Size(max = 120) String deviceName) {
    }

    public record LoginRequest(
            @NotBlank @Size(max = 320) String email,
            @NotBlank @Size(max = 128) String password,
            @Size(max = 120) String deviceName) {
    }

    public record RefreshRequest(@NotBlank @Size(max = 200) String refreshToken) {
    }

    public record ChangePasswordRequest(
            @NotBlank @Size(max = 128) String currentPassword,
            @NotBlank @Size(min = 10, max = 128) String newPassword) {
    }

    public record DeleteAccountRequest(@NotBlank @Size(max = 128) String password,
                                       @NotBlank @Pattern(regexp = "DELETE") String confirmation) {
    }

    public record TokenResponse(String accessToken, String refreshToken, String tokenType, long expiresIn,
                                UserResponse user) {
    }

    public record UserResponse(UUID id, String email, String displayName, Instant createdAt) {

        static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getCreatedAt());
        }
    }

    public record SessionResponse(UUID id, String deviceName, Instant createdAt, Instant lastUsedAt,
                                  Instant expiresAt, boolean current) {
    }

    public record UpdateProfileRequest(@NotBlank @Size(max = 120) String displayName) {
    }
}
