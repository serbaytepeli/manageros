package com.manageros.core.ai.chatgpt;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * HTTP calls of the "Sign in with ChatGPT" token-sharing flow, following OpenAI's documented endpoints only:
 * authorization-code exchange, refresh, revocation, ID-token validation against the published JWKS, and the
 * account's model catalog. Tokens and response bodies are never logged.
 */
@Component
public class ChatGptOAuthClient {

    /** Refresh errors after which the refresh token can never work again. */
    static final Set<String> UNUSABLE_REFRESH = Set.of("invalid_grant", "invalid_refresh_token", "token_expired",
            "refresh_token_expired", "refresh_token_invalidated", "refresh_token_reused");

    public record TokenResponse(String accessToken, String refreshToken, String idToken, long expiresIn, String scope) {
        @Override
        public String toString() {
            return "TokenResponse[<redacted>, expiresIn=" + expiresIn + ", scope=" + scope + "]";
        }
    }

    public record Identity(String subject, String email) {
    }

    public record Model(String slug, String displayName) {
    }

    /** An OAuth/HTTP failure. {@code temporary} errors (network, 5xx) must not erase credentials. */
    public static class OAuthException extends RuntimeException {
        private final String error;
        private final int status;
        private final boolean temporary;

        OAuthException(String error, int status, boolean temporary, Throwable cause) {
            super("ChatGPT sign-in request failed: " + error + (status > 0 ? " (HTTP " + status + ")" : ""), cause);
            this.error = error;
            this.status = status;
            this.temporary = temporary;
        }

        public String error() {
            return error;
        }

        public int status() {
            return status;
        }

        public boolean temporary() {
            return temporary;
        }
    }

    private record Discovery(String jwksUri, String revocationEndpoint, Instant fetchedAt) {
    }

    private final ChatGptProperties props;
    private final ObjectMapper mapper;
    private final RestClient http;
    private final AtomicReference<Discovery> discovery = new AtomicReference<>();

    public ChatGptOAuthClient(ChatGptProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
        HttpClient jdk = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(jdk);
        factory.setReadTimeout(props.httpTimeout());
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public TokenResponse exchangeCode(String clientId, String code, String verifier, String redirectUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", clientId);
        form.add("code", code);
        form.add("code_verifier", verifier);
        form.add("redirect_uri", redirectUri);
        form.add("resource", props.resource());
        return tokens(form);
    }

    /** Refresh with the issued client ID; scope is omitted so the original grant is kept. */
    public TokenResponse refresh(String clientId, String refreshToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("client_id", clientId);
        form.add("refresh_token", refreshToken);
        form.add("resource", props.resource());
        return tokens(form);
    }

    private TokenResponse tokens(MultiValueMap<String, String> form) {
        JsonNode body = postForm(props.tokenEndpoint(), form);
        String access = body.path("access_token").asString(null);
        if (access == null || access.isBlank()) {
            throw new OAuthException("invalid_token_response", 200, false, null);
        }
        return new TokenResponse(access, body.path("refresh_token").asString(null), body.path("id_token").asString(null),
                body.path("expires_in").asLong(3600), body.path("scope").asString(null));
    }

    /**
     * Revokes the refresh token at the published revocation endpoint. Retries network errors and 5xx with
     * backoff; returns false when revocation could not be confirmed.
     */
    public boolean revoke(String clientId, String refreshToken) {
        String endpoint;
        try {
            endpoint = discovery().revocationEndpoint();
        } catch (OAuthException e) {
            return false;
        }
        if (endpoint == null) {
            return false;
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("token", refreshToken);
        form.add("token_type_hint", "refresh_token");
        form.add("client_id", clientId);
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                postForm(endpoint, form);
                return true;
            } catch (OAuthException e) {
                if (!e.temporary()) {
                    return false;
                }
                sleep(300L * attempt);
            }
        }
        return false;
    }

    /** Validates signature (JWKS), issuer, audience (issued client ID), expiry and nonce; returns the identity. */
    public Identity validateIdToken(String idToken, String clientId, String nonce) {
        if (idToken == null || idToken.isBlank()) {
            throw new OAuthException("missing_id_token", 0, false, null);
        }
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(discovery().jwksUri()).build();
        List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
        validators.add(JwtValidators.createDefaultWithIssuer(props.issuer()));
        validators.add(new JwtClaimValidator<List<String>>("aud", aud -> aud != null && aud.contains(clientId)));
        validators.add(new JwtClaimValidator<String>("nonce", nonce::equals));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
        Jwt jwt;
        try {
            jwt = decoder.decode(idToken);
        } catch (JwtException e) {
            throw new OAuthException("invalid_id_token", 0, false, null);
        }
        String sub = jwt.getSubject();
        if (sub == null || sub.isBlank()) {
            throw new OAuthException("invalid_id_token", 0, false, null);
        }
        return new Identity(sub, jwt.getClaimAsString("email"));
    }

    /** The signed-in account's model catalog, keeping server order and only {@code visibility == "list"}. */
    public List<Model> models(String accessToken) {
        JsonNode body;
        try {
            body = http.get().uri(props.apiBaseUrl() + "/v1/models").header("Authorization", "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            throw new OAuthException(errorCode(e.getResponseBodyAsString(StandardCharsets.UTF_8), "http_error"),
                    e.getStatusCode().value(), e.getStatusCode().is5xxServerError() || e.getStatusCode().value() == 429, null);
        } catch (ResourceAccessException e) {
            throw new OAuthException("network_error", 0, true, null);
        }
        List<Model> models = new ArrayList<>();
        if (body != null) {
            for (JsonNode m : body.path("models")) {
                if ("list".equals(m.path("visibility").asString("")) && m.hasNonNull("slug")) {
                    String slug = m.path("slug").asString();
                    models.add(new Model(slug, m.path("display_name").asString(slug)));
                }
            }
        }
        return models;
    }

    private Discovery discovery() {
        Discovery d = discovery.get();
        if (d != null && d.fetchedAt().isAfter(Instant.now().minus(Duration.ofHours(1)))) {
            return d;
        }
        JsonNode doc;
        try {
            doc = http.get().uri(props.discoveryUrl()).accept(MediaType.APPLICATION_JSON).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            throw new OAuthException("discovery_failed", e.getStatusCode().value(), true, null);
        } catch (ResourceAccessException e) {
            throw new OAuthException("network_error", 0, true, null);
        }
        if (doc == null || !doc.hasNonNull("jwks_uri")) {
            throw new OAuthException("discovery_failed", 0, true, null);
        }
        d = new Discovery(doc.path("jwks_uri").asString(), doc.path("revocation_endpoint").asString(null), Instant.now());
        discovery.set(d);
        return d;
    }

    private JsonNode postForm(String url, MultiValueMap<String, String> form) {
        try {
            String body = http.post().uri(url).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON).body(form).retrieve().body(String.class);
            if (body == null || body.isBlank()) {
                return mapper.createObjectNode();
            }
            return mapper.readTree(body);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            throw new OAuthException(errorCode(e.getResponseBodyAsString(StandardCharsets.UTF_8), "http_error"), status,
                    e.getStatusCode().is5xxServerError() || status == 429, null);
        } catch (ResourceAccessException e) {
            throw new OAuthException("network_error", 0, true, null);
        } catch (tools.jackson.core.JacksonException e) {
            throw new OAuthException("invalid_response", 0, true, null);
        }
    }

    /** OAuth errors are {@code {"error":"invalid_grant"}}; API errors are {@code {"error":{"code":"..."}}}. */
    String errorCode(String body, String fallback) {
        try {
            JsonNode node = mapper.readTree(body);
            if (node == null) {
                return fallback;
            }
            JsonNode error = node.path("error");
            if (error.isString()) {
                return error.asString();
            }
            if (error.isObject() && error.hasNonNull("code")) {
                return error.path("code").asString();
            }
            if (node.hasNonNull("code")) {
                return node.path("code").asString();
            }
        } catch (RuntimeException ignored) {
            // not JSON
        }
        return fallback;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
