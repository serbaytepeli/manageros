package com.manageros.core.ai.chatgpt;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * "Sign in with ChatGPT" (plan usage) settings. Only used when the AI service runs the
 * {@code chatgpt_subscription} provider. There is no client secret or API key: dynamic registration issues a
 * per-account client ID. {@code issuer} and {@code apiBaseUrl} are configurable only so tests can use a mock.
 *
 * @param callbackPort        loopback port of {@code http://127.0.0.1:<port>/auth/callback} (0 = any free port)
 * @param callbackBindAddress address the callback listener binds to; 127.0.0.1 outside Docker. In Docker it binds
 *                            inside the container and Compose publishes it on the Mac's 127.0.0.1 only.
 */
@ConfigurationProperties(prefix = "manageros.chatgpt")
public record ChatGptProperties(
        String issuer,
        String apiBaseUrl,
        String resource,
        Integer callbackPort,
        String callbackBindAddress,
        String agentName,
        Duration pendingTtl,
        Duration refreshSkew,
        Duration httpTimeout) {

    public static final String SCOPES = "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct";
    public static final String PLAN_SCOPE = "chatgpt.tokens.use.direct";
    public static final String DYNAMIC_CLIENT = "dynamic_agent_client";

    public ChatGptProperties {
        issuer = trim(issuer, "https://auth.openai.com");
        apiBaseUrl = trim(apiBaseUrl, "https://api.openai.com");
        resource = resource == null || resource.isBlank() ? "https://api.openai.com/v1" : resource;
        callbackPort = callbackPort == null ? 1455 : callbackPort;
        callbackBindAddress = callbackBindAddress == null || callbackBindAddress.isBlank() ? "127.0.0.1" : callbackBindAddress;
        agentName = agentName == null || agentName.isBlank() ? "ManagerOS" : agentName;
        pendingTtl = pendingTtl == null ? Duration.ofMinutes(10) : pendingTtl;
        refreshSkew = refreshSkew == null ? Duration.ofMinutes(2) : refreshSkew;
        httpTimeout = httpTimeout == null ? Duration.ofSeconds(20) : httpTimeout;
    }

    private static String trim(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.replaceAll("/+$", "");
    }

    public String authorizeEndpoint() {
        return issuer + "/api/accounts/authorize";
    }

    public String tokenEndpoint() {
        return issuer + "/api/accounts/oauth/token";
    }

    public String discoveryUrl() {
        return issuer + "/.well-known/openid-configuration";
    }
}
