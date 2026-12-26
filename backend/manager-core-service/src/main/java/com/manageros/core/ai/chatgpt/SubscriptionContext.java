package com.manageros.core.ai.chatgpt;

import java.util.function.Supplier;

/**
 * Carries the calling manager's ChatGPT plan credential from {@code AiGateway} to {@code AiServiceClient} for the
 * duration of one AI call on the current thread. It is cleared in a finally block and never logged.
 */
public final class SubscriptionContext {

    public record Credential(String accessToken, String model) {
        @Override
        public String toString() {
            return "Credential[accessToken=<redacted>, model=" + model + "]";
        }
    }

    private static final ThreadLocal<Credential> CURRENT = new ThreadLocal<>();

    private SubscriptionContext() {
    }

    public static Credential current() {
        return CURRENT.get();
    }

    public static <T> T with(Credential credential, Supplier<T> call) {
        Credential previous = CURRENT.get();
        CURRENT.set(credential);
        try {
            return call.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}
