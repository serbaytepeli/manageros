package com.manageros.ai.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for the Manager AI Service. External providers are opt-in: the default provider is the
 * deterministic, rule-based engine, which never sends data anywhere.
 */
@ConfigurationProperties(prefix = "manageros.ai")
public record AiServiceProperties(
        String internalSecret,
        Duration signatureMaxSkew,
        String provider,
        String speechProvider,
        boolean allowSimulated,
        long maxBodyBytes,
        Anthropic anthropic,
        OpenAi openai) {

    public static final String DETERMINISTIC = "deterministic";
    public static final String ANTHROPIC = "anthropic";
    public static final String OPENAI = "openai";
    public static final String SIMULATED = "simulated";
    public static final String NONE = "none";

    public AiServiceProperties {
        if (internalSecret == null || internalSecret.length() < 32) {
            throw new IllegalStateException("manageros.ai.internal-secret must be at least 32 characters");
        }
        signatureMaxSkew = signatureMaxSkew == null ? Duration.ofMinutes(5) : signatureMaxSkew;
        provider = provider == null || provider.isBlank() ? DETERMINISTIC : provider.trim().toLowerCase();
        speechProvider = speechProvider == null || speechProvider.isBlank() ? NONE : speechProvider.trim().toLowerCase();
        maxBodyBytes = maxBodyBytes <= 0 ? 16L * 1024 * 1024 : maxBodyBytes;
        anthropic = anthropic == null ? new Anthropic(null, null, null, 0, null, true) : anthropic;
        openai = openai == null ? new OpenAi(null, null, null, null, null) : openai;
        if (!java.util.Set.of(DETERMINISTIC, ANTHROPIC, OPENAI).contains(provider)) {
            throw new IllegalStateException("Unsupported manageros.ai.provider: " + provider);
        }
        if (!java.util.Set.of(NONE, SIMULATED, OPENAI).contains(speechProvider)) {
            throw new IllegalStateException("Unsupported manageros.ai.speech-provider: " + speechProvider);
        }
    }

    public boolean simulatedProvider() {
        return DETERMINISTIC.equals(provider);
    }

    /** Anthropic (Claude) settings. The API key is read from configuration and never logged. */
    public record Anthropic(String apiKey, String model, String effort, int maxTokens, Duration timeout,
                            boolean refusalFallback) {
        public Anthropic {
            model = model == null || model.isBlank() ? "claude-opus-5-5" : model;
            effort = effort == null || effort.isBlank() ? "medium" : effort.toLowerCase();
            maxTokens = maxTokens <= 0 ? 16000 : maxTokens;
            timeout = timeout == null ? Duration.ofSeconds(80) : timeout;
        }
    }

    /** OpenAI settings (chat completions + audio transcription). */
    public record OpenAi(String apiKey, String model, String transcriptionModel, String baseUrl, Duration timeout) {
        public OpenAi {
            model = model == null || model.isBlank() ? "gpt-4.1" : model;
            transcriptionModel = transcriptionModel == null || transcriptionModel.isBlank() ? "whisper-1" : transcriptionModel;
            baseUrl = baseUrl == null || baseUrl.isBlank() ? "https://api.openai.com" : baseUrl;
            timeout = timeout == null ? Duration.ofSeconds(80) : timeout;
        }
    }
}
