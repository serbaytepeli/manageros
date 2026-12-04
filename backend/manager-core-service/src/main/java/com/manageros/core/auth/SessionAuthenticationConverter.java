package com.manageros.core.auth;

import com.manageros.core.common.security.AuthenticatedUser;
import com.manageros.core.common.time.TimeService;
import java.util.List;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/** Validates on every request that the session referenced by the access token is still active. */
@Component
public class SessionAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final AuthSessionRepository sessions;
    private final TimeService time;

    public SessionAuthenticationConverter(AuthSessionRepository sessions, TimeService time) {
        this.sessions = sessions;
        this.time = time;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UUID userId;
        UUID sessionId;
        try {
            userId = UUID.fromString(jwt.getSubject());
            sessionId = UUID.fromString(jwt.getClaimAsString("sid"));
        } catch (RuntimeException e) {
            throw new InvalidBearerTokenException("Invalid token");
        }
        AuthSession session = sessions.findById(sessionId)
                .filter(s -> s.getUserId().equals(userId))
                .filter(s -> s.isActive(time.now()))
                .orElseThrow(() -> new InvalidBearerTokenException("Session is no longer valid"));
        return new ManagerAuthenticationToken(new AuthenticatedUser(userId, session.getId()));
    }

    static final class ManagerAuthenticationToken extends AbstractAuthenticationToken {

        private final AuthenticatedUser principal;

        ManagerAuthenticationToken(AuthenticatedUser principal) {
            super(List.of(new SimpleGrantedAuthority("ROLE_MANAGER")));
            this.principal = principal;
            setAuthenticated(true);
        }

        @Override
        public Object getCredentials() {
            return "";
        }

        @Override
        public Object getPrincipal() {
            return principal;
        }
    }
}
