package com.manageros.core.auth;

import com.manageros.core.auth.AuthDtos.SessionResponse;
import com.manageros.core.auth.AuthDtos.TokenResponse;
import com.manageros.core.auth.AuthDtos.UserResponse;
import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.crypto.Hashing;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.error.UnauthorizedException;
import com.manageros.core.common.time.TimeService;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final String INVALID_CREDENTIALS = "Invalid email or password";
    /** Pre-computed hash used to equalise timing when an account does not exist. */
    private final String dummyHash;

    private final UserRepository users;
    private final AuthSessionRepository sessions;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final AuthProperties properties;
    private final LoginRateLimiter rateLimiter;
    private final TimeService time;
    private final ApplicationEventPublisher events;
    private final AuditService audit;
    private final RefreshReuseHandler reuseHandler;
    private final SecureRandom random = new SecureRandom();

    public AuthService(UserRepository users, AuthSessionRepository sessions, RefreshTokenRepository refreshTokens,
                       PasswordEncoder passwordEncoder, TokenService tokenService, AuthProperties properties,
                       LoginRateLimiter rateLimiter, TimeService time, ApplicationEventPublisher events,
                       AuditService audit, RefreshReuseHandler reuseHandler) {
        this.users = users;
        this.sessions = sessions;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.properties = properties;
        this.rateLimiter = rateLimiter;
        this.time = time;
        this.events = events;
        this.audit = audit;
        this.reuseHandler = reuseHandler;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    @Transactional
    public TokenResponse register(AuthDtos.RegisterRequest request, String clientAddress) {
        rateLimiter.checkAllowed("register-ip:" + clientAddress);
        String email = normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            rateLimiter.recordFailure("register-ip:" + clientAddress);
            throw new ConflictException("email-unavailable", "Registration could not be completed with this email");
        }
        String zone = request.timeZone() == null || request.timeZone().isBlank() ? "Europe/Istanbul" : request.timeZone();
        try {
            ZoneId.of(zone);
        } catch (Exception e) {
            throw new BadRequestException("invalid-time-zone", "Unknown time zone");
        }
        User user = users.save(new User(email, passwordEncoder.encode(request.password()), request.displayName().trim()));
        events.publishEvent(new UserRegisteredEvent(user.getId(), request.language() == null ? "tr" : request.language(), zone));
        audit.record(user.getId(), "USER_REGISTERED", "USER", user.getId());
        return createSession(user, request.deviceName());
    }

    @Transactional
    public TokenResponse login(AuthDtos.LoginRequest request, String clientAddress) {
        String email = normalizeEmail(request.email());
        String accountKey = "acct:" + email;
        String ipKey = "ip:" + clientAddress;
        rateLimiter.checkAllowed(accountKey, ipKey);
        User user = users.findByEmail(email).orElse(null);
        String hash = user == null ? dummyHash : user.getPasswordHash();
        boolean matches = passwordEncoder.matches(request.password(), hash);
        if (user == null || !matches) {
            rateLimiter.recordFailure(accountKey, ipKey);
            throw new UnauthorizedException("invalid-credentials", INVALID_CREDENTIALS);
        }
        rateLimiter.reset(accountKey);
        audit.record(user.getId(), "USER_LOGIN", "SESSION", null);
        return createSession(user, request.deviceName());
    }

    /**
     * Rotates a refresh token. Presenting an already-used token is treated as theft: the whole session
     * (token family) is revoked in a separate transaction so the revocation survives the 401 response.
     */
    @Transactional
    public TokenResponse refresh(String rawToken) {
        Instant now = time.now();
        RefreshToken token = refreshTokens.findByTokenHashForUpdate(Hashing.sha256Hex(rawToken))
                .orElseThrow(() -> new UnauthorizedException("invalid-refresh-token", "Invalid refresh token"));
        if (token.getUsedAt() != null) {
            reuseHandler.revokeSessionForReuse(token.getSessionId());
            log.warn("Refresh token reuse detected; session revoked");
            throw new UnauthorizedException("refresh-token-reused", "Invalid refresh token");
        }
        AuthSession session = sessions.findById(token.getSessionId())
                .orElseThrow(() -> new UnauthorizedException("invalid-refresh-token", "Invalid refresh token"));
        if (!session.isActive(now) || token.getExpiresAt().isBefore(now)) {
            throw new UnauthorizedException("invalid-refresh-token", "Invalid refresh token");
        }
        token.markUsed(now);
        session.markUsed(now);
        User user = users.findById(session.getUserId())
                .orElseThrow(() -> new UnauthorizedException("invalid-refresh-token", "Invalid refresh token"));
        return issueTokens(user, session, now);
    }

    @Transactional
    public void logout(UUID userId, UUID sessionId) {
        sessions.findByIdAndUserId(sessionId, userId).ifPresent(s -> s.revoke(time.now(), "LOGOUT"));
    }

    @Transactional
    public void logoutAll(UUID userId) {
        sessions.revokeAllForUser(userId, time.now(), "LOGOUT_ALL");
        audit.record(userId, "USER_LOGOUT_ALL", "SESSION", null);
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> listSessions(UUID userId, UUID currentSessionId) {
        return sessions.findAllByUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByLastUsedAtDesc(userId, time.now())
                .stream()
                .map(s -> new SessionResponse(s.getId(), s.getDeviceName(), s.getCreatedAt(), s.getLastUsedAt(),
                        s.getExpiresAt(), s.getId().equals(currentSessionId)))
                .toList();
    }

    @Transactional
    public void revokeSession(UUID userId, UUID sessionId) {
        AuthSession session = sessions.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> NotFoundException.of("session"));
        session.revoke(time.now(), "REVOKED_BY_USER");
    }

    @Transactional
    public void changePassword(UUID userId, UUID currentSessionId, AuthDtos.ChangePasswordRequest request) {
        User user = users.findById(userId).orElseThrow(() -> NotFoundException.of("user"));
        rateLimiter.checkAllowed("pwd:" + userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            rateLimiter.recordFailure("pwd:" + userId);
            throw new BadRequestException("invalid-current-password", "Current password is incorrect");
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new BadRequestException("password-unchanged", "New password must differ from the current password");
        }
        user.changePassword(passwordEncoder.encode(request.newPassword()));
        sessions.revokeAllForUserExcept(userId, currentSessionId, time.now(), "PASSWORD_CHANGED");
        audit.record(userId, "PASSWORD_CHANGED", "USER", userId);
    }

    @Transactional
    public void verifyPassword(UUID userId, String password) {
        User user = users.findById(userId).orElseThrow(() -> NotFoundException.of("user"));
        rateLimiter.checkAllowed("pwd:" + userId);
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            rateLimiter.recordFailure("pwd:" + userId);
            throw new BadRequestException("invalid-current-password", "Password is incorrect");
        }
    }

    @Transactional(readOnly = true)
    public UserResponse me(UUID userId) {
        return UserResponse.from(users.findById(userId).orElseThrow(() -> NotFoundException.of("user")));
    }

    @Transactional
    public UserResponse updateProfile(UUID userId, AuthDtos.UpdateProfileRequest request) {
        User user = users.findById(userId).orElseThrow(() -> NotFoundException.of("user"));
        user.setDisplayName(request.displayName().trim());
        return UserResponse.from(user);
    }

    private TokenResponse createSession(User user, String deviceName) {
        Instant now = time.now();
        AuthSession session = sessions.save(new AuthSession(user.getId(),
                deviceName == null ? null : deviceName.substring(0, Math.min(deviceName.length(), 120)),
                now, now.plus(properties.sessionTtl())));
        return issueTokens(user, session, now);
    }

    private TokenResponse issueTokens(User user, AuthSession session, Instant now) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant refreshExpiry = now.plus(properties.refreshTokenTtl());
        if (refreshExpiry.isAfter(session.getExpiresAt())) {
            refreshExpiry = session.getExpiresAt();
        }
        refreshTokens.save(new RefreshToken(session.getId(), Hashing.sha256Hex(raw), now, refreshExpiry));
        String access = tokenService.issueAccessToken(user.getId(), session.getId(), now);
        return new TokenResponse(access, raw, "Bearer", tokenService.accessTokenTtlSeconds(), UserResponse.from(user));
    }

    static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    @Service
    public static class RefreshReuseHandler {

        private final AuthSessionRepository sessions;
        private final TimeService time;

        public RefreshReuseHandler(AuthSessionRepository sessions, TimeService time) {
            this.sessions = sessions;
            this.time = time;
        }

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void revokeSessionForReuse(UUID sessionId) {
            sessions.findById(sessionId).ifPresent(s -> s.revoke(time.now(), "REFRESH_TOKEN_REUSE"));
        }
    }
}
