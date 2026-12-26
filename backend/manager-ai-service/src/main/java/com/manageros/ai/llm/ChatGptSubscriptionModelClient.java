package com.manageros.ai.llm;

import com.manageros.ai.config.AiServiceProperties;
import com.manageros.ai.error.AiServiceException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Responses API client for "Sign in with ChatGPT" plan usage. Each request uses the calling manager's own OAuth
 * access token and model (forwarded by the core service), with {@code store:false} and {@code stream:true} as
 * the flow requires. There is no API key and no fallback to paid API billing.
 */
public class ChatGptSubscriptionModelClient implements ModelClient {

    public static final String PROVIDER = AiServiceProperties.CHATGPT_SUBSCRIPTION;

    private static final Logger log = LoggerFactory.getLogger(ChatGptSubscriptionModelClient.class);
    private static final int MAX_ERROR_BODY = 16 * 1024;

    private final AiServiceProperties.ChatGpt config;
    private final ObjectMapper mapper;
    private final HttpClient http;
    private final Supplier<SubscriptionCredential> credentials;

    public ChatGptSubscriptionModelClient(AiServiceProperties.ChatGpt config, ObjectMapper mapper) {
        this(config, mapper, ChatGptSubscriptionModelClient::currentRequestCredential);
    }

    ChatGptSubscriptionModelClient(AiServiceProperties.ChatGpt config, ObjectMapper mapper,
                                   Supplier<SubscriptionCredential> credentials) {
        this.config = config;
        this.mapper = mapper;
        this.credentials = credentials;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    static SubscriptionCredential currentRequestCredential() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return null;
        }
        return (SubscriptionCredential) attrs.getAttribute(SubscriptionCredential.REQUEST_ATTRIBUTE,
                RequestAttributes.SCOPE_REQUEST);
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public String model() {
        SubscriptionCredential c = credentials.get();
        return c == null || c.model() == null ? "chatgpt-plan" : c.model();
    }

    @Override
    public String processingDestination() {
        return "OpenAI – ChatGPT plan (" + URI.create(config.baseUrl()).getHost() + ")";
    }

    @Override
    public boolean billedPerToken() {
        return false;
    }

    @Override
    public Result completeJson(String system, String user, String schemaName, Map<String, Object> schema) {
        SubscriptionCredential credential = credentials.get();
        if (credential == null || credential.accessToken() == null || credential.accessToken().isBlank()
                || credential.model() == null || credential.model().isBlank()) {
            throw SubscriptionErrors.notConnected();
        }
        try {
            return stream(credential, system, user, schemaName, schema, true);
        } catch (CapabilityRejected e) {
            // Structured output is not listed as unsupported, but if an account rejects it, ask for the same
            // schema in the instructions instead. The output is validated the same way either way.
            log.info("ChatGPT plan rejected structured output; retrying with schema in instructions");
            try {
                return stream(credential, system, user, schemaName, schema, false);
            } catch (CapabilityRejected again) {
                throw again.mapped;
            }
        }
    }

    private Result stream(SubscriptionCredential credential, String system, String user, String schemaName,
                          Map<String, Object> schema, boolean structured) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", credential.model());
        body.put("instructions", system + "\n\nRespond with a single JSON object only (no Markdown) that conforms to "
                + "this JSON Schema named \"" + schemaName + "\":\n" + write(schema));
        body.put("input", List.of(Map.of("role", "user",
                "content", List.of(Map.of("type", "input_text", "text", user)))));
        body.put("store", false);
        body.put("stream", true);
        if (structured) {
            body.put("text", Map.of("format", Map.of("type", "json_schema", "name", schemaName, "strict", true,
                    "schema", schema)));
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(config.baseUrl() + "/v1/responses"))
                .timeout(config.timeout())
                .header("Authorization", "Bearer " + credential.accessToken())
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(write(body), StandardCharsets.UTF_8))
                .build();
        HttpResponse<Stream<String>> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofLines());
        } catch (HttpTimeoutException e) {
            throw new AiServiceException(HttpStatus.GATEWAY_TIMEOUT, "ai-timeout", "ChatGPT did not respond in time", e);
        } catch (IOException e) {
            throw AiServiceException.providerUnavailable("ChatGPT could not be reached", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw AiServiceException.providerUnavailable("Interrupted while calling ChatGPT", e);
        }
        String requestId = response.headers().firstValue("x-request-id").orElse(null);
        try (Stream<String> lines = response.body()) {
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                JsonNode error = errorBody(lines);
                String code = error.path("code").asString(null);
                AiServiceException mapped = SubscriptionErrors.map(status, code, requestId);
                log.warn("ChatGPT plan request failed: status={} code={} requestId={}", status, code, requestId);
                if ("subscription_sharing_unsupported_capability".equals(code) && structured
                        && error.path("param").asString("").startsWith("text")) {
                    throw new CapabilityRejected(mapped);
                }
                throw mapped;
            }
            ResponsesStreamParser.Outcome outcome;
            try {
                outcome = new ResponsesStreamParser(mapper, requestId).parse(lines.iterator());
            } catch (java.io.UncheckedIOException e) {
                throw new AiServiceException(HttpStatus.BAD_GATEWAY, SubscriptionErrors.INTERRUPTED,
                        "The ChatGPT response stream was interrupted; try again", e);
            } catch (AiServiceException e) {
                log.warn("ChatGPT plan stream failed: code={} requestId={}", e.code(), requestId);
                throw e;
            }
            String text = outcome.text().strip();
            if (text.isEmpty()) {
                throw AiServiceException.invalidOutput("The ChatGPT response was empty");
            }
            return new Result(stripFence(text), outcome.inputTokens(), outcome.outputTokens());
        }
    }

    /** Reads the error JSON ({@code {"error":{...}}} or {@code {"detail":"..."}}), bounded in size. */
    private JsonNode errorBody(Stream<String> lines) {
        StringBuilder sb = new StringBuilder();
        lines.takeWhile(l -> sb.length() < MAX_ERROR_BODY).forEach(l -> sb.append(l).append('\n'));
        try {
            JsonNode node = mapper.readTree(sb.toString());
            if (node == null) {
                return mapper.createObjectNode();
            }
            return node.has("error") && node.get("error").isObject() ? node.get("error") : node;
        } catch (JacksonException e) {
            return mapper.createObjectNode();
        }
    }

    /** Tolerates a ```json fence when the schema was given only in the instructions. */
    static String stripFence(String text) {
        if (text.startsWith("```")) {
            int start = text.indexOf('\n');
            int end = text.lastIndexOf("```");
            if (start > 0 && end > start) {
                return text.substring(start + 1, end).strip();
            }
        }
        return text;
    }

    private String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }


    private static final class CapabilityRejected extends RuntimeException {
        private final AiServiceException mapped;

        CapabilityRejected(AiServiceException mapped) {
            super(null, null, false, false);
            this.mapped = mapped;
        }
    }
}
