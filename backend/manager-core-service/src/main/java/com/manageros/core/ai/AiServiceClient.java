package com.manageros.core.ai;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.manageros.core.ai.chatgpt.SubscriptionContext;
import com.manageros.core.common.error.ApiException;
import com.manageros.core.common.error.ServiceUnavailableException;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Signed HTTP client for the internal AI service with timeouts and bounded retries. Failures are mapped to
 * problem responses so that AI outages never break manual functionality.
 */
@Component
public class AiServiceClient {

    private static final Logger log = LoggerFactory.getLogger(AiServiceClient.class);

    private final RestClient client;
    private final AiProperties properties;
    private final ObjectMapper mapper;

    public AiServiceClient(AiProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
        HttpClient http = HttpClient.newBuilder().connectTimeout(properties.connectTimeout())
                .version(HttpClient.Version.HTTP_1_1).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(properties.readTimeout());
        this.client = RestClient.builder().baseUrl(properties.serviceUrl()).requestFactory(factory).build();
    }

    public AiContracts.ProviderInfo info() {
        return call("GET", "/internal/v1/info", null, AiContracts.ProviderInfo.class, true);
    }

    public AiContracts.CaptureResponse extract(AiContracts.CaptureRequest request) {
        return call("POST", "/internal/v1/capture/extract", request, AiContracts.CaptureResponse.class, false);
    }

    public AiContracts.ReportResponse generateReport(AiContracts.ReportRequest request) {
        return call("POST", "/internal/v1/reports/generate", request, AiContracts.ReportResponse.class, false);
    }

    public AiContracts.RefineResponse refine(AiContracts.RefineRequest request) {
        return call("POST", "/internal/v1/refine", request, AiContracts.RefineResponse.class, false);
    }

    public AiContracts.TranscribeResponse transcribe(AiContracts.TranscribeRequest request) {
        return call("POST", "/internal/v1/transcribe", request, AiContracts.TranscribeResponse.class, false);
    }

    private <T> T call(String method, String path, Object body, Class<T> type, boolean idempotent) {
        byte[] payload;
        try {
            payload = body == null ? new byte[0] : mapper.writeValueAsBytes(body);
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
        // Generation calls are retried only on connection failures (request never reached the service),
        // so a slow provider is never billed twice; idempotent reads also retry on 5xx.
        int attempts = 1 + properties.maxRetries();
        ApiException last = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                long ts = Instant.now().getEpochSecond();
                SubscriptionContext.Credential sub = SubscriptionContext.current();
                String signature = sub == null
                        ? InternalRequestSigner.sign(properties.internalSecret(), ts, method, path, payload)
                        : InternalRequestSigner.sign(properties.internalSecret(), ts, method, path, payload,
                                sub.accessToken(), sub.model());
                RestClient.RequestBodySpec spec = client.method(org.springframework.http.HttpMethod.valueOf(method))
                        .uri(path)
                        .header(InternalRequestSigner.TIMESTAMP_HEADER, Long.toString(ts))
                        .header(InternalRequestSigner.SIGNATURE_HEADER, signature)
                        .accept(MediaType.APPLICATION_JSON);
                if (sub != null) {
                    spec = spec.header(InternalRequestSigner.SUBSCRIPTION_TOKEN_HEADER, sub.accessToken())
                            .header(InternalRequestSigner.SUBSCRIPTION_MODEL_HEADER, sub.model());
                }
                if (body != null) {
                    spec = spec.contentType(MediaType.APPLICATION_JSON).body(payload);
                }
                return spec.retrieve().body(type);
            } catch (RestClientResponseException e) {
                last = mapError(e.getStatusCode(), e.getResponseBodyAsString(StandardCharsets.UTF_8));
                if (!(idempotent && e.getStatusCode().is5xxServerError())) {
                    throw last;
                }
            } catch (ResourceAccessException e) {
                boolean timeout = e.getCause() instanceof SocketTimeoutException
                        || e.getCause() instanceof java.net.http.HttpTimeoutException;
                log.warn("AI service unreachable (attempt {}/{}): {}", attempt, attempts, e.getCause() == null
                        ? "io" : e.getCause().getClass().getSimpleName());
                last = timeout
                        ? new ApiException(HttpStatus.GATEWAY_TIMEOUT, "ai-timeout", "The AI service did not respond in time")
                        : new ServiceUnavailableException("ai-unavailable", "The AI service is currently unavailable");
                if (timeout && !idempotent) {
                    throw last;
                }
            }
            if (attempt < attempts) {
                try {
                    Thread.sleep(250L * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        throw last;
    }

    private ApiException mapError(HttpStatusCode status, String body) {
        String code = "ai-error";
        try {
            JsonNode node = mapper.readTree(body);
            if (node != null && node.hasNonNull("code")) {
                code = node.get("code").asString();
            }
        } catch (Exception ignored) {
            // body is not JSON; keep generic code
        }
        if (code.startsWith("chatgpt-")) {
            return chatGptError(status, code);
        }
        return switch (status.value()) {
            case 422 -> new ApiException(HttpStatus.BAD_GATEWAY, code, "The AI provider returned an invalid response");
            case 413 -> new ApiException(HttpStatus.CONTENT_TOO_LARGE, code, "The request is too large for AI processing");
            case 400 -> new ApiException(HttpStatus.BAD_REQUEST, code, "The AI request was rejected");
            case 504 -> new ApiException(HttpStatus.GATEWAY_TIMEOUT, code, "The AI provider did not respond in time");
            case 401, 403 -> new ServiceUnavailableException("ai-misconfigured", "The AI service rejected the internal credentials");
            case 503 -> new ServiceUnavailableException(code, "The AI provider is not configured or unavailable");
            default -> new ApiException(HttpStatus.BAD_GATEWAY, code, "The AI provider failed to process the request");
        };
    }

    /**
     * ChatGPT plan errors keep their code. Never surfaced as 401 (that would sign the manager out of ManagerOS).
     */
    private static ApiException chatGptError(HttpStatusCode status, String code) {
        return switch (code) {
            case "chatgpt-usage-limit" -> new ApiException(HttpStatus.TOO_MANY_REQUESTS, code,
                    "Your ChatGPT plan usage limit has been reached");
            case "chatgpt-not-eligible" -> new ApiException(HttpStatus.FORBIDDEN, code,
                    "This ChatGPT account is not eligible to use its plan in ManagerOS");
            case "chatgpt-forbidden" -> new ApiException(HttpStatus.FORBIDDEN, code, "ChatGPT refused this request");
            case "chatgpt-not-connected", "chatgpt-reauth-required" -> new ApiException(HttpStatus.CONFLICT, code,
                    "Sign in to ChatGPT again in Settings");
            case "chatgpt-unsupported" -> new ApiException(HttpStatus.BAD_REQUEST, code,
                    "The selected ChatGPT model or feature is not available for plan usage");
            case "chatgpt-unavailable" -> new ServiceUnavailableException(code, "ChatGPT plan usage is temporarily unavailable");
            case "chatgpt-timeout" -> new ApiException(HttpStatus.GATEWAY_TIMEOUT, code,
                    "ChatGPT did not respond in time; try again");
            case "chatgpt-stream-interrupted" -> new ApiException(HttpStatus.BAD_GATEWAY, code,
                    "The ChatGPT response was interrupted; try again");
            default -> new ApiException(status.is5xxServerError() ? HttpStatus.BAD_GATEWAY : HttpStatus.BAD_REQUEST, code,
                    "ChatGPT could not process the request");
        };
    }
}
