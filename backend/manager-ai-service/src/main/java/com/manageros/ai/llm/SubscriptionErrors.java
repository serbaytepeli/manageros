package com.manageros.ai.llm;

import com.manageros.ai.error.AiServiceException;
import org.springframework.http.HttpStatus;

/**
 * Maps "Sign in with ChatGPT" plan-usage errors (HTTP status and structured {@code error.code}) to stable
 * ManagerOS codes. Nothing here ever retries on a paid API key: OpenAI does not switch billing and neither do we.
 */
public final class SubscriptionErrors {

    /** No usable ChatGPT connection was sent for this request. */
    public static final String NOT_CONNECTED = "chatgpt-not-connected";
    /** The access token or granted scopes were rejected; the manager must sign in again. */
    public static final String REAUTH_REQUIRED = "chatgpt-reauth-required";
    /** The ChatGPT account cannot use its plan in third-party apps. */
    public static final String NOT_ELIGIBLE = "chatgpt-not-eligible";
    /** The plan usage limit (shared with ChatGPT and other apps) was reached. */
    public static final String USAGE_LIMIT = "chatgpt-usage-limit";
    /** Plan usage or routing is temporarily unavailable. */
    public static final String UNAVAILABLE = "chatgpt-unavailable";
    /** The request was blocked by policy or region. */
    public static final String FORBIDDEN = "chatgpt-forbidden";
    /** The selected model or a request feature is not supported in plan usage. */
    public static final String UNSUPPORTED = "chatgpt-unsupported";
    /** The response stream ended before {@code response.completed}. */
    public static final String INTERRUPTED = "chatgpt-stream-interrupted";
    /** ChatGPT did not answer, or the stream went silent, within the configured time. */
    public static final String TIMEOUT = "chatgpt-timeout";

    private SubscriptionErrors() {
    }

    public static AiServiceException notConnected() {
        return new AiServiceException(HttpStatus.CONFLICT, NOT_CONNECTED,
                "ChatGPT is not connected for this account. Connect it in Settings.");
    }

    public static AiServiceException timeout(boolean streamStarted) {
        return new AiServiceException(HttpStatus.GATEWAY_TIMEOUT, TIMEOUT, streamStarted
                ? "ChatGPT stopped responding before the answer was complete; try again"
                : "ChatGPT did not respond in time; try again");
    }

    /**
     * @param status HTTP status before the stream started, or 0 for an error event inside the stream
     * @param code   structured {@code error.code}, may be null
     */
    public static AiServiceException map(int status, String code, String requestId) {
        String suffix = requestId == null || requestId.isBlank() ? "" : " (request " + requestId + ")";
        if (code != null) {
            switch (code) {
                case "subscription_sharing_usage_limit_exceeded":
                    return new AiServiceException(HttpStatus.TOO_MANY_REQUESTS, USAGE_LIMIT,
                            "Your ChatGPT plan usage limit has been reached" + suffix);
                case "subscription_sharing_user_not_eligible":
                    return new AiServiceException(HttpStatus.FORBIDDEN, NOT_ELIGIBLE,
                            "This ChatGPT account is not eligible to use its plan in ManagerOS" + suffix);
                case "subscription_sharing_usage_unavailable", "subscription_sharing_user_unavailable":
                    return new AiServiceException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE,
                            "ChatGPT plan usage is temporarily unavailable" + suffix);
                case "subscription_sharing_invalid_user", "chatpass_v2_scope_not_authorized",
                     "chatpass_v2_invalid_authorization_context", "invalid_token", "token_expired":
                    return new AiServiceException(HttpStatus.UNAUTHORIZED, REAUTH_REQUIRED,
                            "ChatGPT rejected the sign-in; connect ChatGPT again" + suffix);
                case "subscription_sharing_unsupported_capability", "model_not_found":
                    return new AiServiceException(HttpStatus.BAD_REQUEST, UNSUPPORTED,
                            "The selected ChatGPT model or feature is not available for plan usage" + suffix);
                case "subscription_sharing_route_not_supported":
                    return new AiServiceException(HttpStatus.FORBIDDEN, FORBIDDEN,
                            "This request is not supported for ChatGPT plan usage" + suffix);
                default:
                    break;
            }
        }
        return switch (status) {
            case 401 -> new AiServiceException(HttpStatus.UNAUTHORIZED, REAUTH_REQUIRED,
                    "ChatGPT rejected the sign-in; connect ChatGPT again" + suffix);
            case 403 -> new AiServiceException(HttpStatus.FORBIDDEN, FORBIDDEN,
                    "ChatGPT refused this request (policy or region)" + suffix);
            case 429 -> new AiServiceException(HttpStatus.TOO_MANY_REQUESTS, USAGE_LIMIT,
                    "Your ChatGPT plan usage limit has been reached" + suffix);
            case 400, 404 -> new AiServiceException(HttpStatus.BAD_REQUEST, UNSUPPORTED,
                    "The selected ChatGPT model or feature is not available for plan usage" + suffix);
            case 503 -> new AiServiceException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE,
                    "ChatGPT plan usage is temporarily unavailable" + suffix);
            default -> new AiServiceException(HttpStatus.BAD_GATEWAY, "ai-provider-error",
                    "ChatGPT returned an error" + (status > 0 ? " (HTTP " + status + ")" : "") + suffix);
        };
    }
}
