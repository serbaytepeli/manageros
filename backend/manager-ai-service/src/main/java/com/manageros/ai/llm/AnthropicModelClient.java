package com.manageros.ai.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.manageros.ai.config.AiServiceProperties;
import com.manageros.ai.error.AiServiceException;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;

/**
 * Claude via the official Anthropic Java SDK. Uses structured outputs (JSON schema) so responses are
 * machine-validated, and opts into server-side refusal fallbacks (configurable).
 */
public class AnthropicModelClient implements ModelClient {

    static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";

    private final AnthropicClient client;
    private final AiServiceProperties.Anthropic config;

    public AnthropicModelClient(AiServiceProperties.Anthropic config) {
        if (config.apiKey() == null || config.apiKey().isBlank()) {
            throw new IllegalStateException("MANAGEROS_ANTHROPIC_API_KEY is required when manageros.ai.provider=anthropic");
        }
        this.config = config;
        this.client = AnthropicOkHttpClient.builder()
                .apiKey(config.apiKey())
                .timeout(config.timeout())
                .maxRetries(2)
                .build();
    }

    AnthropicModelClient(AnthropicClient client, AiServiceProperties.Anthropic config) {
        this.client = client;
        this.config = config;
    }

    @Override
    public String provider() {
        return "anthropic";
    }

    @Override
    public String model() {
        return config.model();
    }

    @Override
    public String processingDestination() {
        return "Anthropic API (api.anthropic.com)";
    }

    @Override
    public Result completeJson(String system, String user, String schemaName, Map<String, Object> schema) {
        JsonOutputFormat.Schema.Builder schemaBuilder = JsonOutputFormat.Schema.builder();
        schema.forEach((k, v) -> schemaBuilder.putAdditionalProperty(k, JsonValue.from(v)));
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(config.model())
                .maxTokens(config.maxTokens())
                .system(system)
                .outputConfig(OutputConfig.builder()
                        .effort(OutputConfig.Effort.of(config.effort()))
                        .format(JsonOutputFormat.builder().schema(schemaBuilder.build()).build())
                        .build())
                .addUserMessage(user);
        if (config.refusalFallback()) {
            params.putAdditionalHeader("anthropic-beta", FALLBACK_BETA)
                    .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        }
        Message message;
        try {
            message = client.messages().create(params.build());
        } catch (RateLimitException e) {
            throw new AiServiceException(HttpStatus.TOO_MANY_REQUESTS, "ai-provider-rate-limited",
                    "The AI provider is rate limiting requests; try again shortly", e);
        } catch (AnthropicServiceException e) {
            throw AiServiceException.providerUnavailable("The AI provider returned an error (HTTP " + e.statusCode() + ")", e);
        } catch (AnthropicException e) {
            throw AiServiceException.providerUnavailable("The AI provider could not be reached", e);
        }
        StopReason stop = message.stopReason().orElse(null);
        if (StopReason.REFUSAL.equals(stop)) {
            throw new AiServiceException(HttpStatus.UNPROCESSABLE_CONTENT, "ai-refused",
                    "The AI provider declined this request");
        }
        if (StopReason.MAX_TOKENS.equals(stop)) {
            throw AiServiceException.invalidOutput("The AI response was truncated");
        }
        String text = message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(t -> t.text())
                .collect(Collectors.joining());
        if (text.isBlank()) {
            throw AiServiceException.invalidOutput("The AI response was empty");
        }
        return new Result(text, (int) message.usage().inputTokens(), (int) message.usage().outputTokens());
    }
}
