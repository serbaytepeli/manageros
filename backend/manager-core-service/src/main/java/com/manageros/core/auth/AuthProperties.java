package com.manageros.core.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "manageros.security.auth")
public record AuthProperties(
        String jwtSecret,
        String issuer,
        Duration accessTokenTtl,
        Duration refreshTokenTtl,
        Duration sessionTtl,
        int maxLoginAttempts,
        Duration loginAttemptWindow) {

    public AuthProperties {
        if (jwtSecret == null || jwtSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("manageros.security.auth.jwt-secret must be at least 32 bytes");
        }
        issuer = issuer == null ? "manageros-core" : issuer;
        accessTokenTtl = accessTokenTtl == null ? Duration.ofMinutes(15) : accessTokenTtl;
        refreshTokenTtl = refreshTokenTtl == null ? Duration.ofDays(30) : refreshTokenTtl;
        sessionTtl = sessionTtl == null ? Duration.ofDays(90) : sessionTtl;
        maxLoginAttempts = maxLoginAttempts <= 0 ? 5 : maxLoginAttempts;
        loginAttemptWindow = loginAttemptWindow == null ? Duration.ofMinutes(15) : loginAttemptWindow;
    }
}
