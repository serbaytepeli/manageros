package com.manageros.ai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manageros.ai.config.AiServiceProperties;
import com.manageros.ai.error.AiServiceException;
import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** OpenAI Chat Completions with strict JSON-schema output, over plain HTTPS. */
public class OpenAiModelClient implements ModelClient {

    private final RestClient http;
    private final AiServiceProperties.OpenAi config;
    private final ObjectMapper mapper;

    public OpenAiModelClient(AiServiceProperties.OpenAi config, ObjectMapper mapper) {
        if (config.apiKey() == null || config.apiKey().isBlank()) {
            throw new IllegalStateException("MANAGEROS_OPENAI_API_KEY is required when the OpenAI provider is enabled");
        }
        this.config = config;
        this.mapper = mapper;
        this.http = restClient(config);
    }

    static RestClient restClient(AiServiceProperties.OpenAi config) {
        HttpClient jdk = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(jdk);
        factory.setReadTimeout(config.timeout());
        return RestClient.builder()
                .baseUrl(config.baseUrl())
                .requestFactory(factory)
                .defaultHeader("Authorization", "Bearer " + config.apiKey())
                .build();
    }

    @Override
    public String provider() {
        return "openai";
    }

    @Override
    public String model() {
        return config.model();
    }

    @Override
    public String processingDestination() {
        return "OpenAI API (" + java.net.URI.create(config.baseUrl()).getHost() + ")";
    }

    @Override
    public Result completeJson(String system, String user, String schemaName, Map<String, Object> schema) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.model());
        body.put("messages", List.of(Map.of("role", "system", "content", system), Map.of("role", "user", "content", user)));
        body.put("response_format", Map.of("type", "json_schema",
                "json_schema", Map.of("name", schemaName, "strict", true, "schema", schema)));
        JsonNode response;
        try {
            response = http.post().uri("/v1/chat/completions").contentType(MediaType.APPLICATION_JSON).body(body)
                    .retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 429) {
                throw new AiServiceException(HttpStatus.TOO_MANY_REQUESTS, "ai-provider-rate-limited",
                        "The AI provider is rate limiting requests; try again shortly", e);
            }
            throw AiServiceException.providerUnavailable("The AI provider returned an error (HTTP " + e.getStatusCode().value() + ")", e);
        } catch (RestClientException e) {
            throw AiServiceException.providerUnavailable("The AI provider could not be reached", e);
        }
        if (response == null) {
            throw AiServiceException.invalidOutput("The AI response was empty");
        }
        JsonNode choice = response.path("choices").path(0);
        JsonNode message = choice.path("message");
        if (message.hasNonNull("refusal")) {
            throw new AiServiceException(HttpStatus.UNPROCESSABLE_ENTITY, "ai-refused", "The AI provider declined this request");
        }
        if ("length".equals(choice.path("finish_reason").asText())) {
            throw AiServiceException.invalidOutput("The AI response was truncated");
        }
        String content = message.path("content").asText("");
        if (content.isBlank()) {
            throw AiServiceException.invalidOutput("The AI response was empty");
        }
        JsonNode usage = response.path("usage");
        return new Result(content, usage.has("prompt_tokens") ? usage.path("prompt_tokens").asInt() : null,
                usage.has("completion_tokens") ? usage.path("completion_tokens").asInt() : null);
    }

    ObjectMapper mapper() {
        return mapper;
    }
}
