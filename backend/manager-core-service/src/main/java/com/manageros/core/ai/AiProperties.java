package com.manageros.core.ai;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "manageros.ai")
public record AiProperties(
        String serviceUrl,
        String internalSecret,
        Duration connectTimeout,
        Duration readTimeout,
        int maxRetries,
        int dailyRequestLimitPerUser,
        int maxCaptureChars,
        long maxAudioBytes) {

    public AiProperties {
        serviceUrl = serviceUrl == null ? "http://localhost:8081" : serviceUrl;
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(3) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(90) : readTimeout;
        maxRetries = Math.max(0, Math.min(maxRetries, 3));
        dailyRequestLimitPerUser = dailyRequestLimitPerUser <= 0 ? 200 : dailyRequestLimitPerUser;
        maxCaptureChars = maxCaptureChars <= 0 ? 6000 : maxCaptureChars;
        maxAudioBytes = maxAudioBytes <= 0 ? 10 * 1024 * 1024 : maxAudioBytes;
        if (internalSecret == null || internalSecret.length() < 32) {
            throw new IllegalStateException("manageros.ai.internal-secret must be at least 32 characters");
        }
    }
}
