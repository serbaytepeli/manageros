package com.manageros.core.common.security;

import com.manageros.core.common.error.UnauthorizedException;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Resolves the authenticated manager from the security context. The user id is always derived from
 * the validated access token; client-provided user ids are never trusted.
 */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static AuthenticatedUser get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return user;
        }
        throw new UnauthorizedException("unauthenticated", "Authentication required");
    }

    public static UUID id() {
        return get().userId();
    }
}
