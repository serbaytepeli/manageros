package com.manageros.core.ai;

import com.manageros.core.ai.chatgpt.ChatGptConnectionService;
import com.manageros.core.ai.chatgpt.SubscriptionContext;
import com.manageros.core.common.error.ApiException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.RateLimitedException;
import com.manageros.core.usage.AiUsageService;
import com.manageros.core.user.PreferencesService;
import com.manageros.core.user.UserPreferences;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

/**
 * Single entry point for every AI call. Enforces the manager's AI preferences, external-processing consent,
 * per-user usage limits and in-flight de-duplication, and records usage metadata.
 */
@Service
public class AiGateway {

    public record AiStatus(boolean aiEnabled, boolean available, String provider, String model, boolean simulated,
                           boolean external, String processingDestination, boolean consentRequired,
                           boolean consentGranted, boolean speechAvailable, boolean speechExternal,
                           boolean speechSimulated) {
    }

    public static final String CHATGPT_SUBSCRIPTION = "chatgpt_subscription";
    private static final String SPEECH_FEATURE = "SPEECH_TO_TEXT";

    private final AiServiceClient client;
    private final PreferencesService preferences;
    private final AiUsageService usage;
    private final AiProperties properties;
    private final ChatGptConnectionService chatGpt;
    private final AtomicReference<CachedInfo> cachedInfo = new AtomicReference<>();
    private final ConcurrentHashMap<String, Boolean> inFlight = new ConcurrentHashMap<>();

    private record CachedInfo(AiContracts.ProviderInfo info, Instant fetchedAt) {
    }

    public AiGateway(AiServiceClient client, PreferencesService preferences, AiUsageService usage, AiProperties properties,
                     ChatGptConnectionService chatGpt) {
        this.chatGpt = chatGpt;
        this.client = client;
        this.preferences = preferences;
        this.usage = usage;
        this.properties = properties;
    }

    public AiContracts.ProviderInfo providerInfo() {
        CachedInfo cached = cachedInfo.get();
        if (cached != null && cached.fetchedAt().isAfter(Instant.now().minus(Duration.ofMinutes(5)))) {
            return cached.info();
        }
        AiContracts.ProviderInfo info = client.info();
        cachedInfo.set(new CachedInfo(info, Instant.now()));
        return info;
    }

    public AiStatus status(UUID ownerId) {
        UserPreferences prefs = preferences.getEntity(ownerId);
        try {
            AiContracts.ProviderInfo info = providerInfo();
            return new AiStatus(prefs.isAiEnabled(), true, info.provider(), info.model(), info.simulated(),
                    info.external(), info.processingDestination(), info.external(), prefs.getExternalAiConsentAt() != null,
                    info.speechAvailable(), info.speechExternal(), info.speechSimulated());
        } catch (ApiException e) {
            return new AiStatus(prefs.isAiEnabled(), false, null, null, false, false, null, false,
                    prefs.getExternalAiConsentAt() != null, false, false, false);
        }
    }

    /** Verifies preferences and consent before any user data is assembled for AI processing. */
    public AiContracts.ProviderInfo ensureAllowed(UUID ownerId, boolean speech) {
        UserPreferences prefs = preferences.getEntity(ownerId);
        if (!prefs.isAiEnabled()) {
            throw new ConflictException("ai-disabled", "AI processing is disabled in your preferences (manual-only mode)");
        }
        AiContracts.ProviderInfo info = providerInfo();
        boolean external = speech ? info.speechExternal() : info.external();
        if (speech && !info.speechAvailable()) {
            throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "speech-unavailable",
                    "Speech-to-text is not configured");
        }
        if (external && prefs.getExternalAiConsentAt() == null) {
            throw new ConflictException("external-ai-consent-required",
                    "External AI processing requires your explicit consent: " + info.processingDestination());
        }
        if (!speech && isChatGptSubscription(info)) {
            // Only this manager's own ChatGPT connection can be used; never another account's, never a paid API.
            chatGpt.checkUsable(ownerId);
        }
        if (usage.usedInLast24h(ownerId) >= properties.dailyRequestLimitPerUser()) {
            throw new RateLimitedException("ai-usage-limit", "Daily AI usage limit reached");
        }
        return info;
    }

    /**
     * Runs an AI call, de-duplicating concurrent identical requests (e.g. repeated button presses) and
     * recording usage for both success and failure.
     */
    public <T> T execute(UUID ownerId, String feature, String dedupeKey, Supplier<T> call, Function<T, AiContracts.Usage> usageOf) {
        String key = ownerId + ":" + feature + ":" + dedupeKey;
        if (inFlight.putIfAbsent(key, Boolean.TRUE) != null) {
            throw new ConflictException("ai-request-in-progress", "An identical AI request is already in progress");
        }
        long start = System.nanoTime();
        boolean subscription = !SPEECH_FEATURE.equals(feature) && isChatGptSubscription(providerInfo());
        SubscriptionContext.Credential credential = null;
        try {
            T result;
            if (subscription) {
                credential = chatGpt.credentialFor(ownerId);
                result = SubscriptionContext.with(credential, call);
            } else {
                result = call.get();
            }
            usage.record(ownerId, feature, usageOf.apply(result), "SUCCESS", elapsed(start));
            if (credential != null) {
                chatGpt.onAiSuccess(ownerId, credential.accessToken());
            }
            return result;
        } catch (ApiException e) {
            usage.record(ownerId, feature, null, e.getCode().contains("timeout") ? "TIMEOUT" : "FAILED", elapsed(start));
            if (credential != null && e.getCode().startsWith("chatgpt-")) {
                // Tied to the token this request used, so a late failure cannot mark a newer connection.
                chatGpt.onAiError(ownerId, e.getCode(), credential.accessToken());
            }
            throw e;
        } finally {
            inFlight.remove(key);
        }
    }

    public boolean chatGptSubscriptionActive() {
        try {
            return isChatGptSubscription(providerInfo());
        } catch (ApiException e) {
            return false;
        }
    }

    private static boolean isChatGptSubscription(AiContracts.ProviderInfo info) {
        return CHATGPT_SUBSCRIPTION.equals(info.provider());
    }

    public int dailyLimit() {
        return properties.dailyRequestLimitPerUser();
    }

    private static long elapsed(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}
