package com.manageros.ai.llm;

/**
 * The calling manager's ChatGPT plan access token and selected model, passed by the core service on each
 * request (HMAC-signed). It lives only for the duration of one request: it is never stored, cached or logged.
 */
public record SubscriptionCredential(String accessToken, String model) {

    public static final String REQUEST_ATTRIBUTE = SubscriptionCredential.class.getName();

    @Override
    public String toString() {
        return "SubscriptionCredential[accessToken=<redacted>, model=" + model + "]";
    }
}
