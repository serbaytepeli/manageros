package com.manageros.core.common.security;

import java.util.UUID;

public record AuthenticatedUser(UUID userId, UUID sessionId) {
}
