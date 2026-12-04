package com.manageros.core.auth;

import java.util.UUID;

/** Published inside the registration transaction so modules can seed per-user defaults. */
public record UserRegisteredEvent(UUID userId, String language, String timeZone) {
}
